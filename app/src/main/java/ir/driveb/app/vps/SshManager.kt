package ir.driveb.app.vps

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/** Result of a remote shell command executed over SSH. */
data class SshResult(
    val output: String = "",
    val exitCode: Int = -1,
    val error: String? = null
) {
    val ok: Boolean get() = error == null && exitCode == 0
    /** Combined text for display; prefers stdout and appends stderr when present. */
    val text: String
        get() {
            val out = output.trimEnd()
            val err = error?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            return when {
                out.isNotEmpty() && err != null -> "$out\n$err"
                out.isNotEmpty() -> out
                err != null -> err
                else -> ""
            }
        }
}

/**
 * Minimal SSH command runner on top of JSch, reusing the credentials already stored
 * for SFTP servers. One session is cached per server id so polling the live overview
 * does not pay a full SSH handshake on every refresh.
 */
object SshManager {

    private const val MAX_OUTPUT_CHARS = 300_000

    private val sessions = ConcurrentHashMap<Long, Session>()
    private val locks = ConcurrentHashMap<Long, Mutex>()

    private fun lockFor(id: Long): Mutex = locks.getOrPut(id) { Mutex() }

    fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /** Wrap [command] so it runs with sudo (non-interactive) when requested. */
    fun privileged(command: String, useSudo: Boolean): String =
        if (useSudo) "sudo -n sh -c " + shQuote(command) else command

    private fun buildSession(config: ServerConfig): Session {
        val jsch = JSch()
        val keyText = config.privateKey.trim()
        if (keyText.isNotEmpty()) {
            val passphrase = if (config.keyPassphrase.isNotEmpty()) config.keyPassphrase.toByteArray() else null
            jsch.addIdentity(
                "driveb_key_${System.nanoTime()}",
                keyText.toByteArray(),
                null,
                passphrase
            )
        }
        val host = config.host.trim()
        val port = if (config.port > 0) config.port else 22
        val user = config.username.ifBlank { "root" }
        val session = jsch.getSession(user, host, port)
        if (config.password.isNotEmpty() && keyText.isEmpty()) {
            session.setPassword(config.password)
        }
        val props = Properties()
        props["StrictHostKeyChecking"] = "no"
        props["PreferredAuthentications"] = if (keyText.isNotEmpty()) {
            "publickey,password,keyboard-interactive"
        } else {
            "password,keyboard-interactive,publickey"
        }
        props["ServerAliveInterval"] = "30"
        props["ServerAliveCountMax"] = "3"
        session.setConfig(props)
        session.timeout = 20000
        session.connect(15000)
        return session
    }

    private suspend fun sessionFor(config: ServerConfig, forceNew: Boolean): Session {
        val key = if (config.id != 0L) config.id else Long.MIN_VALUE
        val mutex = lockFor(key)
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val existing = sessions[key]
                if (!forceNew && existing != null && existing.isConnected) return@withContext existing
                runCatching { existing?.disconnect() }
                sessions.remove(key)
                val fresh = buildSession(config)
                sessions[key] = fresh
                fresh
            }
        }
    }

    fun isAlive(serverId: Long): Boolean = sessions[serverId]?.isConnected == true

    fun disconnect(serverId: Long) {
        sessions.remove(serverId)?.let { runCatching { it.disconnect() } }
    }

    fun disconnectAll() {
        val all = sessions.values.toList()
        sessions.clear()
        all.forEach { runCatching { it.disconnect() } }
    }

    suspend fun exec(config: ServerConfig, command: String, timeoutMs: Int = 25_000): SshResult {
        if (config.host.isBlank()) return SshResult(error = "Missing host")
        var session: Session? = null
        var lastError: String? = null
        for (attempt in 0..1) {
            try {
                val s = sessionFor(config, forceNew = attempt > 0)
                session = s
                val result = withContext(Dispatchers.IO) { runCommand(s, command, timeoutMs) }
                if (result.error == null || result.error == "session closed" && attempt == 1) {
                    return result
                }
                // A dropped connection is retried once with a fresh session.
                lastError = result.error
                if (result.error != null && result.exitCode == -1) {
                    disconnect(config.id)
                    continue
                }
                return result
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                disconnect(config.id)
            }
        }
        return SshResult(error = lastError ?: "SSH error")
    }

    private fun runCommand(session: Session, command: String, timeoutMs: Int): SshResult {
        var channel: ChannelExec? = null
        try {
            val ch = session.openChannel("exec") as ChannelExec
            channel = ch
            ch.setCommand(command)
            ch.setInputStream(null)
            val stdout = ByteArrayOutputStream()
            val stderr = ByteArrayOutputStream()
            ch.outputStream = stdout
            ch.setErrStream(stderr)
            ch.connect(timeoutMs.coerceAtLeast(3000))
            val input = ch.inputStream
            val buffer = ByteArray(8192)
            val deadline = System.currentTimeMillis() + timeoutMs
            var total = 0
            while (true) {
                while (input.available() > 0) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    if (total < MAX_OUTPUT_CHARS) {
                        val keep = (MAX_OUTPUT_CHARS - total).coerceAtMost(read)
                        stdout.write(buffer, 0, keep)
                        total += keep
                    }
                }
                if (ch.isClosed) break
                if (System.currentTimeMillis() > deadline) {
                    runCatching { ch.disconnect() }
                    val truncated = stdout.toString("UTF-8")
                    val msg = if (input.available() > 0) truncated else truncated
                    return SshResult(
                        output = msg,
                        exitCode = -1,
                        error = "Timed out"
                    )
                }
                Thread.sleep(25)
            }
            val exit = runCatching { ch.exitStatus }.getOrDefault(-1)
            val errText = stderr.toString("UTF-8").trim()
            val outText = stdout.toString("UTF-8")
            return SshResult(output = outText, exitCode = exit, error = errText.ifEmpty { null })
        } catch (e: Exception) {
            return SshResult(error = e.message ?: e.javaClass.simpleName, exitCode = -1)
        } finally {
            runCatching { channel?.disconnect() }
        }
    }

    /** Quick connectivity test: runs a harmless command and reports success. */
    suspend fun test(config: ServerConfig): SshResult = exec(config, "echo DriveB-SSH-OK && uname -s", 12000)
}
