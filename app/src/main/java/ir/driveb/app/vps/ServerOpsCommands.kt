package ir.driveb.app.vps

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Which download managers / helpers are available on the server. */
data class DownloadManagers(
    val aria2: Boolean = false,
    val aria2Running: Boolean = false,
    val qbit: Boolean = false,
    val qbitRunning: Boolean = false,
    val transmission: Boolean = false,
    val transmissionRunning: Boolean = false,
    val ytdlp: Boolean = false,
    val freeKb: Long = 0L
) {
    val any: Boolean get() = aria2 || qbit || transmission
}

/** One entry in a download manager's queue. */
data class ServerDownload(
    val id: String,
    val name: String,
    /** active, waiting, paused, done or error */
    val status: String,
    val totalBytes: Long = 0L,
    val doneBytes: Long = 0L,
    val speedBps: Long = 0L,
    val dir: String = "",
    /** aria2, qbit or transmission */
    val manager: String = ""
) {
    val progress: Float
        get() = if (totalBytes > 0L) (doneBytes.toDouble() / totalBytes.toFloat()).toFloat().coerceIn(0f, 1f) else 0f
}

/** Docker container row. */
data class DockerContainer(
    val id: String,
    val name: String,
    val image: String,
    val state: String,
    val status: String,
    val ports: String
) {
    val running: Boolean get() = state.equals("running", ignoreCase = true)
}

data class DockerImage(val repository: String, val id: String, val size: String)

data class DockerStat(val name: String, val cpu: String, val mem: String)

data class CertInfo(val name: String, val domains: String, val expires: String)

data class DayTraffic(val day: String, val rxBytes: Long, val txBytes: Long)

data class VnstatSummary(
    val iface: String = "",
    val todayRx: Long = 0L,
    val todayTx: Long = 0L,
    val monthRx: Long = 0L,
    val monthTx: Long = 0L,
    val totalRx: Long = 0L,
    val totalTx: Long = 0L,
    val days: List<DayTraffic> = emptyList()
)

data class TrafficSnapshot(
    val interfaces: List<String> = emptyList(),
    val iface: String = "",
    val rxSpeed: Long = 0L,
    val txSpeed: Long = 0L,
    val rxTotal: Long = 0L,
    val txTotal: Long = 0L,
    val established: Int = 0,
    val listening: Int = 0,
    val timeWait: Int = 0,
    val connections: List<String> = emptyList()
)

data class DiskMount(
    val device: String,
    val mount: String,
    val sizeKb: Long,
    val usedKb: Long,
    val availKb: Long,
    val percent: Int
)

data class InstallApp(val slug: String, val titleEn: String, val titleFa: String)

/** Shell command builders and parsers for the server operations toolkit. */
object ServerOpsCommands {

    val ALL_APPS: List<InstallApp> = listOf(
        InstallApp("wordpress", "WordPress", "وردپرس"),
        InstallApp("n8n", "n8n automation", "اتوماسیون n8n"),
        InstallApp("nextcloud", "Nextcloud", "نکست‌کلود"),
        InstallApp("gitea", "Gitea", "گیت‌آ"),
        InstallApp("vaultwarden", "Vaultwarden", "Vaultwarden"),
        InstallApp("wireguard", "WireGuard", "WireGuard")
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // ---------- Helpers ----------

    fun jq(value: String): String {
        val sb = StringBuilder("\"")
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        return sb.append('"').toString()
    }

    private fun sections(output: String): Map<String, List<String>> {
        val result = LinkedHashMap<String, MutableList<String>>()
        var current: MutableList<String>? = null
        for (line in output.lineSequence()) {
            if (line.startsWith("##")) {
                current = result.getOrPut(line.removePrefix("##").trim().uppercase()) { ArrayList() }
            } else {
                current?.add(line)
            }
        }
        return result
    }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonObject?.str(key: String): String = (this?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject?.num(key: String): Long = (this?.get(key) as? JsonPrimitive)?.longOrNull ?: 0L

    /** Extracts the first JSON value from aria2/curl output (curl may print errors before it). */
    private fun parseJsonElement(text: String): JsonElement? {
        val start = text.indexOfFirst { it == '{' || it == '[' }
        if (start < 0) return null
        val candidate = text.substring(start).trim()
        return runCatching { json.parseToJsonElement(candidate) }.getOrNull()
    }

    // ---------- Detection ----------

    val DETECT: String = """
        export LC_ALL=C
        echo "##ARIA2"; command -v aria2c 2>/dev/null || echo ""
        echo "##ARIA2RPC"; (systemctl is-active aria2c 2>/dev/null || echo "inactive")
        echo "##QBIT"; command -v qbittorrent-nox 2>/dev/null || echo ""
        echo "##QBITRPC"; (systemctl is-active qbittorrent-nox 2>/dev/null || systemctl is-active qbittorrent 2>/dev/null || echo "inactive")
        echo "##TRANS"; command -v transmission-daemon 2>/dev/null || echo ""
        echo "##TRANSRPC"; (systemctl is-active transmission-daemon 2>/dev/null || echo "inactive")
        echo "##YTDLP"; (yt-dlp --version 2>/dev/null || youtube-dl --version 2>/dev/null || echo "")
        echo "##FREE"; df -Pk / 2>/dev/null | tail -n1
    """.trimIndent()

    fun parseManagers(output: String): DownloadManagers {
        val s = sections(output)
        fun val_(k: String) = s[k].orEmpty().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val free = s["FREE"].orEmpty().firstOrNull()?.trim()?.split(Regex("\\s+"))?.getOrNull(3)?.toLongOrNull() ?: 0L
        return DownloadManagers(
            aria2 = val_("ARIA2").isNotEmpty(),
            aria2Running = val_("ARIA2RPC").startsWith("active"),
            qbit = val_("QBIT").isNotEmpty(),
            qbitRunning = val_("QBITRPC").startsWith("active"),
            transmission = val_("TRANS").isNotEmpty(),
            transmissionRunning = val_("TRANSRPC").startsWith("active"),
            ytdlp = val_("YTDLP").isNotEmpty(),
            freeKb = free
        )
    }

    // ---------- aria2 (JSON-RPC on 127.0.0.1:6800) ----------

    private fun aria2Call(method: String, params: String, secret: String): String {
        val token = if (secret.isBlank()) "" else "token:${jq(secret)},"
        val payload = "{\"jsonrpc\":\"2.0\",\"id\":\"driveb\",\"method\":\"$method\",\"params\":[$token$params]}"
        return "curl -s --max-time 20 -H 'Content-Type: application/json' -d ${SshManager.shQuote(payload)} http://127.0.0.1:6800/jsonrpc"
    }

    fun aria2List(secret: String): String {
        val keys = "[\"gid\",\"status\",\"totalLength\",\"completedLength\",\"downloadSpeed\",\"dir\",\"bittorrent\",\"files\"]"
        return listOf(
            "export LC_ALL=C",
            "echo \"##ACTIVE\"; " + aria2Call("aria2.tellActive", "[$keys]", secret),
            "echo \"##WAITING\"; " + aria2Call("aria2.tellWaiting", "[0,60,$keys]", secret),
            "echo \"##STOPPED\"; " + aria2Call("aria2.tellStopped", "[0,40,$keys]", secret),
            "echo \"##END\""
        ).joinToString("\n")
    }

    fun aria2Add(url: String, dir: String, secret: String, filename: String = ""): String {
        val opts = StringBuilder("{")
        if (dir.isNotBlank()) opts.append("\"dir\":${jq(dir)}")
        if (filename.isNotBlank()) {
            if (opts.length > 1) opts.append(",")
            opts.append("\"out\":${jq(filename)}")
        }
        opts.append("}")
        val params = "[${jq(url)}],$opts"
        return "export LC_ALL=C; " + aria2Call("aria2.addUri", params, secret)
    }

    fun aria2Action(action: String, gid: String, secret: String): String {
        val method = when (action) {
            "pause" -> "aria2.pause"
            "unpause" -> "aria2.unpause"
            "remove" -> "aria2.remove"
            "removeResult" -> "aria2.removeDownloadResult"
            else -> "aria2.tellStatus"
        }
        return "export LC_ALL=C; " + aria2Call(method, "[${jq(gid)}]", secret)
    }

    fun aria2PurgeStopped(secret: String): String =
        "export LC_ALL=C; " + aria2Call("aria2.purgeDownloadResult", "[]", secret)

    // ---------- qBittorrent (WebUI API on 127.0.0.1:8080) ----------

    private fun qbitBase(port: Int, scheme: String): String =
        "${scheme}://127.0.0.1:${port.coerceIn(1, 65535)}/api/v2"

    private fun qbitLogin(port: Int, scheme: String, user: String, pass: String): String {
        val base = qbitBase(port, scheme)
        val cookie = "/tmp/driveb-qbit.cookies"
        return "rm -f $cookie; curl -s --max-time 15 -c $cookie -H 'Referer: ${base.substringBefore("/api")}' " +
            "--data-urlencode ${SshManager.shQuote("username=$user")} --data-urlencode ${SshManager.shQuote("password=$pass")} " +
            "${qbitBase(port, scheme)}/auth/login"
    }

    fun qbitList(port: Int, scheme: String, user: String, pass: String): String {
        val base = qbitBase(port, scheme)
        val cookie = "/tmp/driveb-qbit.cookies"
        return listOf(
            "export LC_ALL=C",
            qbitLogin(port, scheme, user, pass),
            "echo",
            "curl -s --max-time 20 -b $cookie '${base}/torrents/info'",
            "rm -f $cookie"
        ).joinToString("\n")
    }

    fun qbitAdd(url: String, dir: String, port: Int, scheme: String, user: String, pass: String): String {
        val base = qbitBase(port, scheme)
        val cookie = "/tmp/driveb-qbit.cookies"
        return listOf(
            "export LC_ALL=C",
            qbitLogin(port, scheme, user, pass),
            "echo",
            "curl -s --max-time 20 -b $cookie --data-urlencode ${SshManager.shQuote("urls=$url")} " +
                (if (dir.isNotBlank()) "--data-urlencode ${SshManager.shQuote("savepath=$dir")} " else "") +
                "'${base}/torrents/add'",
            "rm -f $cookie"
        ).joinToString("\n")
    }

    fun qbitAction(action: String, hash: String, port: Int, scheme: String, user: String, pass: String): String {
        val base = qbitBase(port, scheme)
        val cookie = "/tmp/driveb-qbit.cookies"
        val endpoint = when (action) {
            "pause" -> "torrents/pause"
            "resume" -> "torrents/resume"
            "delete" -> "torrents/delete"
            else -> "torrents/info"
        }
        val extra = if (action == "delete") " --data-urlencode 'deleteFiles=true'" else ""
        return listOf(
            "export LC_ALL=C",
            qbitLogin(port, scheme, user, pass),
            "echo",
            "curl -s --max-time 20 -b $cookie --data-urlencode ${SshManager.shQuote("hashes=$hash")}$extra '${base}/$endpoint'",
            "rm -f $cookie"
        ).joinToString("\n")
    }

    // ---------- Transmission (transmission-remote CLI) ----------

    private fun transAuth(user: String, pass: String): String =
        if (user.isNotBlank()) " -n ${SshManager.shQuote("$user:$pass")}" else ""

    fun transmissionList(user: String, pass: String): String =
        "export LC_ALL=C; transmission-remote 127.0.0.1:9091${transAuth(user, pass)} -l 2>&1"

    fun transmissionAdd(url: String, dir: String, user: String, pass: String): String {
        val dirPart = if (dir.isNotBlank()) " -w ${SshManager.shQuote(dir)}" else ""
        return "export LC_ALL=C; transmission-remote 127.0.0.1:9091${transAuth(user, pass)}$dirPart -a ${SshManager.shQuote(url)} 2>&1 && echo ADDED"
    }

    fun transmissionAction(action: String, id: String, user: String, pass: String): String {
        val flag = when (action) {
            "pause" -> "-S"
            "resume" -> "-s"
            "delete" -> "-r"
            else -> ""
        }
        val safeId = id.filter { it.isDigit() }.ifBlank { "0" }
        return "export LC_ALL=C; transmission-remote 127.0.0.1:9091${transAuth(user, pass)} $flag $safeId 2>&1 && echo OK"
    }

    // ---------- yt-dlp ----------

    /** Installs yt-dlp through apt or pip when it is missing (best effort). */
    fun ytdlpInstall(useSudo: Boolean): String {
        val inner = "(command -v yt-dlp >/dev/null 2>&1) && { echo ALREADY; exit 0; }; " +
            "(apt-get update -qq >/dev/null 2>&1; DEBIAN_FRONTEND=noninteractive apt-get install -y yt-dlp >/dev/null 2>&1 || " +
            "python3 -m pip install -U --break-system-packages yt-dlp >/dev/null 2>&1 || pip3 install -U yt-dlp >/dev/null 2>&1); " +
            "command -v yt-dlp >/dev/null 2>&1 && echo INSTALLED || echo FAILED"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    /** Builds a background yt-dlp job; the PID and the log path are printed. */
    fun ytdlpBackground(url: String, dir: String, format: String, useSudo: Boolean, logTag: String): String {
        val safeDir = dir.ifBlank { "/root/downloads" }
        val safeFormat = format.filter { it.isLetterOrDigit() || it in "+[]=,:;._/- " }.ifBlank { "best" }
        val log = "/tmp/driveb-ytdlp-${logTag.filter { it.isLetterOrDigit() }}.log"
        val inner = "mkdir -p ${SshManager.shQuote(safeDir)} && cd ${SshManager.shQuote(safeDir)} && " +
            "(nohup yt-dlp -N 4 --no-playlist -f ${SshManager.shQuote(safeFormat)} " +
            "-P ${SshManager.shQuote(safeDir)} -o '%(title).160B [%(id)s].%(ext)s' " +
            "${SshManager.shQuote(url)} > $log 2>&1 & echo ${'$'}! > $log.pid) ; sleep 1; echo \"PID=\$(cat $log.pid 2>/dev/null || echo 0)\"; echo \"LOG=$log\""
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    /** Runs yt-dlp synchronously (short videos / metadata) and returns its tail output. */
    fun ytdlpSync(url: String, dir: String, format: String, useSudo: Boolean): String {
        val safeDir = dir.ifBlank { "/root/downloads" }
        val safeFormat = format.filter { it.isLetterOrDigit() || it in "+[]=,:;._/- " }.ifBlank { "best" }
        val inner = "mkdir -p ${SshManager.shQuote(safeDir)} && yt-dlp --no-playlist --no-progress -f ${SshManager.shQuote(safeFormat)} " +
            "-P ${SshManager.shQuote(safeDir)} -o '%(title).160B [%(id)s].%(ext)s' ${SshManager.shQuote(url)} 2>&1 | tail -n 25"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    fun ytdlpLog(logPath: String): String =
        "export LC_ALL=C; { tail -n 30 -- ${SshManager.shQuote(logPath)} 2>/dev/null; echo \"---PID $(cat ${SshManager.shQuote(logPath)}.pid 2>/dev/null || echo 0)\"; " +
            "pid=\$(cat ${SshManager.shQuote(logPath)}.pid 2>/dev/null || echo 0); if [ \"\$pid\" != \"0\" ] && kill -0 \"\$pid\" 2>/dev/null; then echo RUNNING; else echo STOPPED; fi; }"

    // ---------- Download parsers ----------

    private fun basename(path: String): String = path.trimEnd('/').substringAfterLast('/')

    private fun aria2Entries(section: List<String>?, fallback: String): List<ServerDownload> {
        val arr = parseJsonElement(section.orEmpty().joinToString("\n"))?.arr() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el.obj() ?: return@mapNotNull null
            val files = o["files"] as? JsonArray
            val firstFile = files?.firstOrNull()?.obj()
            val btName = ((o["bittorrent"] as? JsonObject)?.get("info") as? JsonObject)?.str("name")
            val name = btName.ifBlank { basename(firstFile.str("path")) }.ifBlank { o.str("gid") }
            val status = when (o.str("status").lowercase()) {
                "active" -> "active"
                "waiting" -> "waiting"
                "paused" -> "paused"
                "complete" -> "done"
                "error", "removed" -> "error"
                else -> fallback
            }
            ServerDownload(
                id = o.str("gid"),
                name = name,
                status = status,
                totalBytes = o.num("totalLength"),
                doneBytes = o.num("completedLength"),
                speedBps = o.num("downloadSpeed"),
                dir = o.str("dir"),
                manager = "aria2"
            )
        }
    }

    fun parseAria2(output: String): List<ServerDownload> {
        val s = sections(output)
        return aria2Entries(s["ACTIVE"], "active") +
            aria2Entries(s["WAITING"], "waiting") +
            aria2Entries(s["STOPPED"], "done")
    }

    fun parseQbit(output: String): List<ServerDownload> {
        val arr = parseJsonElement(output)?.arr() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el.obj() ?: return@mapNotNull null
            val rawState = o.str("state")
            val status = when {
                rawState.contains("paused", true) || rawState.equals("stoppedDL", true) -> "paused"
                rawState.contains("error", true) || rawState.contains("missing", true) -> "error"
                rawState.contains("UP", true) || rawState.equals("uploading", true) -> "done"
                rawState.contains("DL", true) || rawState.equals("downloading", true) || rawState.equals("metaDL", true) -> "active"
                rawState.equals("queuedDL", true) || rawState.equals("queuedUP", true) || rawState.contains("checking", true) -> "waiting"
                else -> "waiting"
            }
            ServerDownload(
                id = o.str("hash"),
                name = o.str("name"),
                status = status,
                totalBytes = o.num("size"),
                doneBytes = o.num("completed"),
                speedBps = o.num("dlspeed"),
                dir = o.str("save_path"),
                manager = "qbit"
            )
        }
    }

    private fun sizeTextToBytes(text: String): Long {
        val t = text.trim().uppercase()
        val num = t.substringBefore(' ').toDoubleOrNull() ?: return 0L
        return when {
            t.endsWith("TB") || t.endsWith("TIB") -> (num * 1099511627776.0).toLong()
            t.endsWith("GB") || t.endsWith("GIB") -> (num * 1073741824.0).toLong()
            t.endsWith("MB") || t.endsWith("MIB") -> (num * 1048576.0).toLong()
            t.endsWith("KB") || t.endsWith("KIB") -> (num * 1024.0).toLong()
            else -> num.toLong()
        }
    }

    fun parseTransmission(output: String): List<ServerDownload> {
        val result = ArrayList<ServerDownload>()
        val statuses = listOf("Done", "Idle", "Downloading", "Stopped", "Queued", "Verifying", "Seeding", "Up & Down")
        for (line in output.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || !trimmed.first().isDigit()) continue
            val tokens = trimmed.split(Regex("\\s+"))
            if (tokens.size < 8) continue
            val id = tokens[0].toLongOrNull() ?: continue
            val donePct = tokens[1].removeSuffix("%").toIntOrNull() ?: 0
            val statusIdx = tokens.indexOfFirst { tok -> statuses.any { it.equals(tok, true) } || tok.startsWith("Up &", true) }
            if (statusIdx < 0) continue
            // Status may be two tokens ("Up & Down").
            val statusToken = if (tokens[statusIdx].startsWith("Up", true) && tokens.getOrNull(statusIdx + 1).equals("&", true)) {
                tokens[statusIdx]
            } else tokens[statusIdx]
            val statusWord = if (tokens[statusIdx].startsWith("Up", true)) "Up & Down" else statusToken
            val nameStart = if (statusWord == "Up & Down") statusIdx + 3 else statusIdx + 1
            val name = tokens.drop(nameStart).joinToString(" ").ifBlank { "Torrent #$id" }
            val status = when {
                statusWord.startsWith("Down", true) || statusWord.startsWith("Up", true) -> "active"
                statusWord.equals("Stopped", true) -> "paused"
                statusWord.equals("Idle", true) -> if (donePct >= 100) "done" else "waiting"
                statusWord.equals("Verifying", true) || statusWord.equals("Queued", true) -> "waiting"
                else -> if (donePct >= 100) "done" else "waiting"
            }
            // Have column lies between Done and ETA; value can be "None" or "12.3 MB" (two tokens).
            val haveText = if (tokens.getOrNull(2).equals("None", true)) "0"
            else if (tokens.getOrNull(3)?.any { it.isLetter() } == true && tokens.getOrNull(2)?.toDoubleOrNull() != null)
                "${tokens[2]} ${tokens[3]}" else tokens.getOrNull(2).orEmpty()
            val have = sizeTextToBytes(haveText)
            result += ServerDownload(
                id = id.toString(),
                name = name,
                status = status,
                doneBytes = have,
                totalBytes = if (donePct > 0 && donePct < 100) have * 100 / donePct else have,
                manager = "transmission"
            )
        }
        return result
    }

    // ---------- Docker ----------

    val DOCKER_LIST: String = """
        export LC_ALL=C
        echo "##VER"; docker --version 2>&1
        echo "##PS"; docker ps -a --format '{{.ID}}|{{.Names}}|{{.Image}}|{{.State}}|{{.Status}}|{{.Ports}}' 2>&1 | head -n 80
        echo "##IMAGES"; docker images --format '{{.Repository}}:{{.Tag}}|{{.ID}}|{{.Size}}' 2>&1 | head -n 80
        echo "##STATS"; docker stats --no-stream --format '{{.Name}}|{{.CPUPerc}}|{{.MemUsage}}' 2>&1 | head -n 40
        echo "##COMPOSE"; (docker compose version 2>/dev/null || docker-compose --version 2>/dev/null || echo "")
    """.trimIndent()

    fun dockerInstall(useSudo: Boolean): String {
        val inner = "(command -v docker >/dev/null 2>&1) && echo ALREADY || { " +
            "curl -fsSL https://get.docker.com -o /tmp/get-docker.sh && sh /tmp/get-docker.sh >/dev/null 2>&1; }; " +
            "systemctl enable --now docker >/dev/null 2>&1; docker --version 2>&1"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    private fun safeName(name: String): String = name.filter { it.isLetterOrDigit() || it in "-_.@:/" }

    fun dockerAction(action: String, name: String, useSudo: Boolean): String {
        val n = safeName(name)
        val cmd = when (action) {
            "start", "stop", "restart", "pause", "unpause" -> "docker $action $n 2>&1"
            "rm" -> "docker rm -f $n 2>&1"
            "logs" -> "docker logs --tail 200 $n 2>&1 | tail -n 200"
            "inspect" -> "docker inspect -f '{{.Name}} {{.State.Status}} {{.Config.Image}} {{range .NetworkSettings.Networks}}{{.IPAddress}} {{end}}' $n 2>&1"
            "update" -> "docker pull ${SshManager.shQuote(safeName(name).substringBefore("|"))} >/dev/null 2>&1 && echo pulled"
            else -> "echo unknown"
        }
        return "export LC_ALL=C; " + SshManager.privileged(cmd, useSudo) + "; echo DONE"
    }

    fun dockerPull(image: String, useSudo: Boolean): String {
        val img = image.filter { it.isLetterOrDigit() || it in "-_.@:/" }
        return "export LC_ALL=C; " + SshManager.privileged("docker pull $img 2>&1 | tail -n 8", useSudo)
    }

    /** Runs a "docker run" service with an auto-restart policy. */
    fun dockerRun(image: String, name: String, ports: String, volumes: String, useSudo: Boolean): String {
        val img = image.filter { it.isLetterOrDigit() || it in "-_.@:/" }
        val n = safeName(name).ifBlank { "driveb-" + img.substringAfterLast('/').substringBefore(':').filter { it.isLetterOrDigit() } }
        val p = ports.split(",").mapNotNull { part -> part.trim().takeIf { it.matches(Regex("[0-9]+:[0-9]+(/[a-z]+)?")) } }.flatMap { listOf("-p", it) }.joinToString(" ")
        val v = volumes.split(",").mapNotNull { part -> part.trim().takeIf { it.contains(":") && !it.contains("'") && !it.contains(" ") } }.flatMap { listOf("-v", SshManager.shQuote(it)) }.joinToString(" ")
        val cmd = "docker run -d --restart unless-stopped --name $n $p $v $img 2>&1 | tail -n 3"
        return "export LC_ALL=C; " + SshManager.privileged(cmd, useSudo)
    }

    fun dockerPrune(what: String, useSudo: Boolean): String {
        val cmd = when (what) {
            "images" -> "docker image prune -af 2>&1 | tail -n 5"
            "volumes" -> "docker volume prune -f 2>&1 | tail -n 5"
            "builder" -> "docker builder prune -af 2>&1 | tail -n 5"
            else -> "docker system prune -af 2>&1 | tail -n 8"
        }
        return "export LC_ALL=C; " + SshManager.privileged(cmd, useSudo)
    }

    // ---------- Docker parsers ----------

    fun dockerVersion(output: String): String =
        sections(output)["VER"].orEmpty().firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    fun parseDockerContainers(output: String): List<DockerContainer> =
        sections(output)["PS"].orEmpty().mapNotNull { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("Cannot") || line.contains("permission denied", true)) return@mapNotNull null
            val p = line.split("|")
            if (p.size < 5) return@mapNotNull null
            DockerContainer(
                id = p[0].trim(),
                name = p[1].trim(),
                image = p[2].trim(),
                state = p[3].trim(),
                status = p[4].trim(),
                ports = p.getOrNull(5).orEmpty().trim()
            )
        }

    fun parseDockerImages(output: String): List<DockerImage> =
        sections(output)["IMAGES"].orEmpty().mapNotNull { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("Cannot")) return@mapNotNull null
            val p = line.split("|")
            if (p.size < 3) return@mapNotNull null
            DockerImage(p[0].trim(), p[1].trim(), p[2].trim())
        }

    fun parseDockerStats(output: String): List<DockerStat> =
        sections(output)["STATS"].orEmpty().mapNotNull { raw ->
            val p = raw.trim().split("|")
            if (p.size < 3) return@mapNotNull null
            DockerStat(p[0].trim(), p[1].trim(), p[2].trim())
        }

    // ---------- One-click app installers (Docker Compose + shared Caddy) ----------

    private const val BASE_DIR = "/opt/driveb-apps"

    private fun cleanDomain(input: String): String =
        input.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")

    /** Keeps only URL/YAML-safe characters, generating a strong random one when too short. */
    private fun sanitizePassword(input: String): String {
        val cleaned = input.filter { it.isLetterOrDigit() && it.code < 128 }
        if (cleaned.length >= 8) return cleaned
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        return (1..20).map { chars[kotlin.random.Random.nextInt(chars.length)] }.joinToString("")
    }

    private fun heredoc(path: String, lines: List<String>, append: Boolean = false): String =
        (if (append) "cat >> ${SshManager.shQuote(path)}" else "cat > ${SshManager.shQuote(path)}") +
            " <<'DRIVEB_EOF'\n" + lines.joinToString("\n") + "\nDRIVEB_EOF"

    private fun caddyCompose(): List<String> = listOf(
        "services:",
        "  caddy:",
        "    image: caddy:2",
        "    container_name: driveb-caddy",
        "    restart: unless-stopped",
        "    ports:",
        "      - \"80:80\"",
        "      - \"443:443\"",
        "      - \"443:443/udp\"",
        "    volumes:",
        "      - ./Caddyfile:/etc/caddy/Caddyfile",
        "      - caddy_data:/data",
        "      - caddy_config:/config",
        "    networks:",
        "      - driveb-net",
        "volumes:",
        "  caddy_data:",
        "  caddy_config:",
        "networks:",
        "  driveb-net:",
        "    external: true"
    )

    private fun appCompose(app: InstallApp, domain: String, dbPassword: String, adminPassword: String): List<String> {
        val net = listOf("networks:", "  driveb-net:", "    external: true")
        val sharedNet = listOf("    networks:", "      - driveb-net")
        return when (app.slug) {
            "wordpress" -> listOf(
                "services:",
                "  db:",
                "    image: mariadb:11",
                "    container_name: driveb-wp-db",
                "    restart: unless-stopped",
                "    environment:",
                "      MARIADB_ROOT_PASSWORD: $dbPassword",
                "      MARIADB_DATABASE: wordpress",
                "      MARIADB_USER: wp",
                "      MARIADB_PASSWORD: $dbPassword",
                "    volumes:",
                "      - wp_db:/var/lib/mysql"
            ) + sharedNet + listOf(
                "  web:",
                "    image: wordpress:latest",
                "    container_name: driveb-wordpress",
                "    restart: unless-stopped",
                "    depends_on:",
                "      - db",
                "    environment:",
                "      WORDPRESS_DB_HOST: db",
                "      WORDPRESS_DB_USER: wp",
                "      WORDPRESS_DB_PASSWORD: $dbPassword",
                "      WORDPRESS_DB_NAME: wordpress",
                "    volumes:",
                "      - wp_data:/var/www/html"
            ) + sharedNet + listOf("volumes:", "  wp_db:", "  wp_data:") + net
            "n8n" -> listOf(
                "services:",
                "  web:",
                "    image: n8nio/n8n:latest",
                "    container_name: driveb-n8n",
                "    restart: unless-stopped",
                "    environment:",
                "      N8N_HOST: $domain",
                "      N8N_PROTOCOL: https",
                "      WEBHOOK_URL: https://$domain/",
                "      GENERIC_TIMEZONE: UTC",
                "      N8N_SECURE_COOKIE: \"false\"",
                "    volumes:",
                "      - n8n_data:/home/node/.n8n"
            ) + sharedNet + listOf("volumes:", "  n8n_data:") + net
            "nextcloud" -> listOf(
                "services:",
                "  db:",
                "    image: mariadb:11",
                "    container_name: driveb-nc-db",
                "    restart: unless-stopped",
                "    environment:",
                "      MARIADB_ROOT_PASSWORD: $dbPassword",
                "      MARIADB_DATABASE: nextcloud",
                "      MARIADB_USER: nc",
                "      MARIADB_PASSWORD: $dbPassword",
                "    volumes:",
                "      - nc_db:/var/lib/mysql"
            ) + sharedNet + listOf(
                "  web:",
                "    image: nextcloud:latest",
                "    container_name: driveb-nextcloud",
                "    restart: unless-stopped",
                "    depends_on:",
                "      - db",
                "    environment:",
                "      MYSQL_HOST: db",
                "      MYSQL_DATABASE: nextcloud",
                "      MYSQL_USER: nc",
                "      MYSQL_PASSWORD: $dbPassword",
                "      NEXTCLOUD_ADMIN_USER: admin",
                "      NEXTCLOUD_ADMIN_PASSWORD: $adminPassword",
                "      NEXTCLOUD_TRUSTED_DOMAINS: $domain",
                "    volumes:",
                "      - nc_data:/var/www/html"
            ) + sharedNet + listOf("volumes:", "  nc_db:", "  nc_data:") + net
            "gitea" -> listOf(
                "services:",
                "  web:",
                "    image: gitea/gitea:latest",
                "    container_name: driveb-gitea",
                "    restart: unless-stopped",
                "    environment:",
                "      USER_UID: \"1000\"",
                "      USER_GID: \"1000\"",
                "      GITEA__server__DOMAIN: $domain",
                "      GITEA__server__ROOT_URL: https://$domain/",
                "    volumes:",
                "      - gitea_data:/data"
            ) + sharedNet + listOf("volumes:", "  gitea_data:") + net
            "vaultwarden" -> listOf(
                "services:",
                "  web:",
                "    image: vaultwarden/server:latest",
                "    container_name: driveb-vaultwarden",
                "    restart: unless-stopped",
                "    environment:",
                "      DOMAIN: https://$domain",
                "      SIGNUPS_ALLOWED: \"true\"",
                "    volumes:",
                "      - vw_data:/data"
            ) + sharedNet + listOf("volumes:", "  vw_data:") + net
            else -> listOf(
                "services:",
                "  web:",
                "    image: lscr.io/linuxserver/wireguard:latest",
                "    container_name: driveb-wireguard",
                "    restart: unless-stopped",
                "    cap_add:",
                "      - NET_ADMIN",
                "      - SYS_MODULE",
                "    environment:",
                "      PUID: \"1000\"",
                "      PGID: \"1000\"",
                "      TZ: UTC",
                "      SERVERURL: $domain",
                "      SERVERPORT: \"51820\"",
                "      PEERS: \"3\"",
                "      PEERDNS: auto",
                "      ALLOWEDIPS: 0.0.0.0/0",
                "    sysctls:",
                "      net.ipv4.conf.all.src_valid_mark: \"1\"",
                "    ports:",
                "      - \"51820:51820/udp\"",
                "    volumes:",
                "      - wg_config:/config"
            ) + sharedNet + listOf("volumes:", "  wg_config:") + net
        }
    }

    private fun appProxyTarget(app: InstallApp): String = when (app.slug) {
        "n8n" -> "driveb-n8n:5678"
        "gitea" -> "driveb-gitea:3000"
        "wireguard" -> ""
        else -> "driveb-${app.slug}:80"
    }

    fun installCommand(
        app: InstallApp,
        rawDomain: String,
        email: String,
        dbPassword: String,
        adminPassword: String,
        useSudo: Boolean
    ): String {
        val domain = cleanDomain(rawDomain)
        if (domain.isBlank() || !domain.matches(Regex("[a-z0-9.-]+"))) {
            return "echo 'ERROR: invalid domain'"
        }
        val safeDb = sanitizePassword(dbPassword)
        val safeAdmin = sanitizePassword(adminPassword)
        val base = BASE_DIR
        val q = { s: String -> SshManager.shQuote(s) }
        val lines = ArrayList<String>()
        lines += "set -e"
        lines += "export LC_ALL=C"
        lines += "D=$q(domain)"
        lines += "BASE=$base"
        lines += "mkdir -p \"\$BASE/${app.slug}\" \"\$BASE/caddy\""
        lines += "if ! command -v docker >/dev/null 2>&1; then curl -fsSL https://get.docker.com -o /tmp/get-docker.sh && sh /tmp/get-docker.sh >/dev/null 2>&1 || true; fi"
        lines += "systemctl enable --now docker >/dev/null 2>&1 || true"
        lines += "docker network inspect driveb-net >/dev/null 2>&1 || docker network create driveb-net >/dev/null"
        lines += "if [ ! -f \"\$BASE/caddy/Caddyfile\" ]; then"
        lines += if (email.isNotBlank() && email.contains("@")) "printf '{\\n    email %s\\n}\\n' $q(email) > \"\$BASE/caddy/Caddyfile\""
        else "printf '{\\n}\\n' > \"\$BASE/caddy/Caddyfile\""
        lines += "fi"
        lines += "if [ ! -f \"\$BASE/caddy/compose.yml\" ]; then"
        lines += heredoc("\$BASE/caddy/compose.yml", caddyCompose()).replace("\$BASE", "$base")
        lines += "fi"
        lines += "docker compose -p driveb-caddy -f \"\$BASE/caddy/compose.yml\" up -d >/dev/null 2>&1 || docker-compose -p driveb-caddy -f \"\$BASE/caddy/compose.yml\" up -d >/dev/null 2>&1 || true"
        lines += appendCompose(app, domain, safeDb, safeAdmin, base)
        lines += "cd \"\$BASE/${app.slug}\" && (docker compose -p driveb-${app.slug} -f compose.yml up -d --pull always 2>&1 || docker-compose -p driveb-${app.slug} -f compose.yml up -d 2>&1) | tail -n 15"
        val target = appProxyTarget(app)
        if (target.isNotBlank()) {
            lines += "if ! grep -q '# app:${app.slug}' \"\$BASE/caddy/Caddyfile\"; then"
            lines += heredoc(
                "\$BASE/caddy/Caddyfile",
                listOf("", "# app:${app.slug}", "$domain {", "    reverse_proxy $target", "}"),
                append = true
            ).replace("\$BASE", "$base")
            lines += "fi"
            lines += "docker exec driveb-caddy caddy reload --config /etc/caddy/Caddyfile >/dev/null 2>&1 || docker restart driveb-caddy >/dev/null 2>&1 || true"
        }
        lines += "echo INSTALLED_OK"
        lines += "echo ADMIN_USER=admin"
        lines += "echo ADMIN_PASSWORD=$safeAdmin"
        lines += "echo DB_PASSWORD=$safeDb"
        return "export LC_ALL=C; " + SshManager.privileged("sh -s <<'DRIVEB_INSTALL'\n" + lines.joinToString("\n") + "\nDRIVEB_INSTALL", useSudo)
    }

    private fun appendCompose(
        app: InstallApp,
        domain: String,
        dbPassword: String,
        adminPassword: String,
        base: String
    ): String {
        val path = "$base/${app.slug}/compose.yml"
        return heredoc(path, appCompose(app, domain, dbPassword, adminPassword))
    }

    fun uninstallCommand(app: InstallApp, useSudo: Boolean): String {
        val slug = app.slug
        val base = BASE_DIR
        val script = listOf(
            "cd $base/$slug 2>/dev/null && (docker compose -p driveb-$slug down --volumes 2>&1 || docker-compose -p driveb-$slug down -v 2>&1) | tail -n 8 || true",
            "rm -rf $base/$slug",
            "CF=$base/caddy/Caddyfile",
            "if [ -f \"\$CF\" ]; then awk -v tag='# app:$slug' 'BEGIN{s=0} \$0==tag{s=1;next} s==1&&\$0==\"}\"{s=0;next} s==0{print}' \"\$CF\" > \"\$CF.tmp\" && mv \"\$CF.tmp\" \"\$CF\"; fi",
            "docker exec driveb-caddy caddy reload --config /etc/caddy/Caddyfile >/dev/null 2>&1 || true",
            "echo UNINSTALLED_OK"
        ).joinToString("\n")
        return "export LC_ALL=C; " + SshManager.privileged("sh -s <<'DRIVEB_UNINSTALL'\n$script\nDRIVEB_UNINSTALL", useSudo)
    }

    // ---------- Let's Encrypt (certbot) ----------

    fun certbotInstall(provider: String, useSudo: Boolean): String {
        val extra = when (provider) {
            "cloudflare" -> " python3-certbot-dns-cloudflare"
            "digitalocean" -> " python3-certbot-dns-digitalocean"
            "duckdns" -> " python3-certbot-dns-duckdns"
            else -> ""
        }
        val inner = "export DEBIAN_FRONTEND=noninteractive; apt-get update -qq >/dev/null 2>&1; " +
            "apt-get install -y certbot$extra >/dev/null 2>&1 || true; certbot --version 2>&1"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    /** Certbot HTTP-01 certificate. mode = "nginx" (install + reload) or "standalone". */
    fun leSingle(domain: String, email: String, mode: String, useSudo: Boolean): String {
        val d = cleanDomain(domain)
        val m = if (mode == "nginx") "--nginx" else "--standalone"
        val inner = "certbot certonly $m -d ${SshManager.shQuote(d)} --non-interactive --agree-tos " +
            "--email ${SshManager.shQuote(email.trim())} --keep-until-expiring --expand 2>&1 | tail -n 25"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    /** Certbot DNS-01 wildcard certificate (*.domain + domain). */
    fun leWildcard(domain: String, email: String, provider: String, token: String, useSudo: Boolean): String {
        val d = cleanDomain(domain)
        val (plugin, pkg, credLine) = when (provider) {
            "digitalocean" -> Triple("dns-digitalocean", "python3-certbot-dns-digitalocean", "dns_digitalocean_token = ${token.trim()}")
            "duckdns" -> Triple("dns-duckdns", "python3-certbot-dns-duckdns", "dns_duckdns_token = ${token.trim()}")
            else -> Triple("dns-cloudflare", "python3-certbot-dns-cloudflare", "dns_cloudflare_api_token = ${token.trim()}")
        }
        val credPath = "/root/.secrets/certbot/$provider.ini"
        val script = listOf(
            "set -e",
            "command -v certbot >/dev/null 2>&1 || { export DEBIAN_FRONTEND=noninteractive; apt-get update -qq >/dev/null 2>&1; apt-get install -y certbot $pkg >/dev/null 2>&1 || true; }",
            "dpkg -s $pkg >/dev/null 2>&1 || { export DEBIAN_FRONTEND=noninteractive; apt-get install -y $pkg >/dev/null 2>&1 || true; }",
            "mkdir -p /root/.secrets/certbot && chmod 700 /root/.secrets/certbot",
            heredoc(credPath, listOf(credLine)),
            "chmod 600 ${SshManager.shQuote(credPath)}",
            "certbot certonly --$plugin --$plugin-credentials ${SshManager.shQuote(credPath)} " +
                "--cert-name ${SshManager.shQuote(d)} -d ${SshManager.shQuote(d)} -d ${SshManager.shQuote("*.${d}")} " +
                "--non-interactive --agree-tos --email ${SshManager.shQuote(email.trim())} --expand 2>&1 | tail -n 25"
        ).joinToString("\n")
        return "export LC_ALL=C; " + SshManager.privileged("sh -s <<'DRIVEB_WILD'\n$script\nDRIVEB_WILD", useSudo)
    }

    val LE_LIST: String = "export LC_ALL=C; certbot certificates 2>&1 | head -n 200"

    fun leRenew(force: Boolean, useSudo: Boolean): String {
        val flag = if (force) " --force-renewal" else ""
        return "export LC_ALL=C; " + SshManager.privileged("certbot renew$flag --non-interactive 2>&1 | tail -n 25", useSudo)
    }

    fun leStatus(useSudo: Boolean): String =
        "export LC_ALL=C; " + SshManager.privileged(
            "(certbot --version 2>&1 || echo 'certbot not installed'); " +
                "(systemctl list-timers --all --no-pager 2>/dev/null | grep -i certbot || echo 'no timer'); " +
                "(ls -1 /etc/letsencrypt/live 2>/dev/null || echo 'no certificates')",
            useSudo
        )

    fun parseCertificates(output: String): List<CertInfo> {
        val result = ArrayList<CertInfo>()
        var name = ""; var domains = ""; var expires = ""
        fun flush() {
            if (name.isNotBlank()) result += CertInfo(name, domains, expires)
            name = ""; domains = ""; expires = ""
        }
        for (line in output.lineSequence()) {
            val t = line.trim()
            when {
                t.startsWith("Certificate Name:") -> { flush(); name = t.substringAfter(":").trim() }
                t.startsWith("Domains:") -> domains = t.substringAfter(":").trim()
                t.startsWith("Expiry Date:") -> expires = t.substringAfter(":").substringBefore("(").trim()
            }
        }
        flush()
        return result
    }

    // ---------- Traffic & connections ----------

    /** Interface list for the traffic picker. */
    val TRAFFIC_IFACES: String = "export LC_ALL=C; cat /proc/net/dev 2>/dev/null | tail -n +3 | cut -d: -f1 | tr -d ' ' | head -n 20"

    private fun netdevSum(iface: String): String {
        val safe = iface.filter { it.isLetterOrDigit() || it in "._-" }
        return if (safe.isBlank())
            "awk 'NR>2 { gsub(\":\", \"\", \$1); if (\$1 != \"lo\") { rx += \$2; tx += \$10 } } END { print rx+0, tx+0 }' /proc/net/dev"
        else
            "awk -v i='$safe' 'NR>2 { gsub(\":\", \"\", \$1); if (\$1 == i) { print \$2+0, \$10+0 } }' /proc/net/dev | tail -n1"
    }

    /** Samples interface counters 1 second apart plus socket counts. */
    fun trafficSample(iface: String): String {
        val sum = netdevSum(iface)
        return listOf(
            "export LC_ALL=C",
            "echo \"##DEV1\"; $sum",
            "echo \"##EST\"; (ss -Htn state established 2>/dev/null | wc -l || echo 0)",
            "echo \"##LISTEN\"; (ss -Htln 2>/dev/null | wc -l || echo 0)",
            "echo \"##TIMEWAIT\"; (ss -Htn state time-wait 2>/dev/null | wc -l || echo 0)",
            "echo \"##CONN\"; (ss -Htunp 2>/dev/null | head -n 40 || echo '')",
            "sleep 1",
            "echo \"##DEV2\"; $sum"
        ).joinToString("\n")
    }

    fun parseTraffic(output: String, iface: String): TrafficSnapshot {
        val s = sections(output)
        fun pair(key: String): Pair<Long, Long> {
            val parts = s[key].orEmpty().firstOrNull { it.isNotBlank() }?.trim()?.split(Regex("\\s+")).orEmpty()
            return (parts.getOrNull(0)?.toLongOrNull() ?: 0L) to (parts.getOrNull(1)?.toLongOrNull() ?: 0L)
        }
        fun count(key: String): Int = s[key].orEmpty().firstOrNull { it.isNotBlank() }?.trim()?.toIntOrNull() ?: 0
        val (rx1, tx1) = pair("DEV1")
        val (rx2, tx2) = pair("DEV2")
        return TrafficSnapshot(
            iface = iface.ifBlank { "all" },
            rxSpeed = (rx2 - rx1).coerceAtLeast(0L),
            txSpeed = (tx2 - tx1).coerceAtLeast(0L),
            rxTotal = rx2,
            txTotal = tx2,
            established = count("EST"),
            listening = count("LISTEN"),
            timeWait = count("TIMEWAIT"),
            connections = s["CONN"].orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        )
    }

    fun parseInterfaces(output: String): List<String> =
        output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it.length <= 24 }.toList()

    /** vnStat daily/monthly traffic in JSON form. */
    val VNSTAT_JSON: String = "export LC_ALL=C; vnstat --json 2>/dev/null | head -c 60000"

    fun vnstatInfoCommand(useSudo: Boolean): String {
        val inner = "(vnstat --json 2>/dev/null | head -c 60000 || echo '{}')"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    val VNSTAT_INSTALL: String = "export LC_ALL=C; command -v vnstat >/dev/null 2>&1 && echo ALREADY || " +
        SshManager.privileged(
            "export DEBIAN_FRONTEND=noninteractive; apt-get update -qq >/dev/null 2>&1; apt-get install -y vnstat >/dev/null 2>&1 || true; " +
                "systemctl enable --now vnstat >/dev/null 2>&1 || true; (vnstat --version 2>&1 | head -n1 || echo FAILED)",
            true
        )

    fun parseVnstat(text: String): VnstatSummary {
        val root = runCatching { json.parseToJsonElement(text.trim().let { if (it.startsWith("{")) it else "{}" }) }.getOrNull()?.obj()
            ?: return VnstatSummary()
        val ifaces = root["interfaces"] as? JsonArray ?: return VnstatSummary()
        val first = ifaces.firstOrNull()?.obj() ?: return VnstatSummary()
        val name = first.str("name")
        val traffic = first["traffic"] as? JsonObject
        val total = traffic?.get("total") as? JsonObject
        val days = (traffic?.get("days") as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el?.obj() ?: return@mapNotNull null
            val date = o["date"] as? JsonObject
            val label = if (date != null) "%02d-%02d".format(date.num("month"), date.num("day"))
            else "%02d-%02d".format(o.num("year") % 100L, o.num("month"))
            DayTraffic(day = label, rxBytes = o.num("rx"), txBytes = o.num("tx"))
        }.takeLast(14)
        val currentMonth = (traffic?.get("month") as? JsonArray)?.lastOrNull()?.obj()
        return VnstatSummary(
            iface = name,
            todayRx = days.lastOrNull()?.rxBytes ?: 0L,
            todayTx = days.lastOrNull()?.txBytes ?: 0L,
            monthRx = currentMonth?.num("rx") ?: 0L,
            monthTx = currentMonth?.num("tx") ?: 0L,
            totalRx = total?.num("rx") ?: 0L,
            totalTx = total?.num("tx") ?: 0L,
            days = days
        )
    }

    // ---------- Disk & cleanup ----------

    val DISK_LIST: String = """
        export LC_ALL=C
        echo "##DF"; df -PkT -x tmpfs -x devtmpfs -x squashfs -x overlay 2>/dev/null | tail -n +2 | head -n 40
        echo "##INODES"; df -Pi -x tmpfs -x devtmpfs -x squashfs 2>/dev/null | tail -n +2 | head -n 20
        echo "##DU"; du -xh --max-depth=1 / 2>/dev/null | sort -rh | head -n 15
        echo "##BIGLOGS"; find /var/log -xdev -type f -size +50M 2>/dev/null | head -n 15
        echo "##JOURNAL"; journalctl --disk-usage 2>/dev/null || true
        echo "##APT"; du -sh /var/cache/apt /var/lib/apt/lists /tmp /var/tmp 2>/dev/null
        echo "##DOCKER"; docker system df 2>/dev/null || true
    """.trimIndent()

    fun parseDisks(output: String): List<DiskMount> =
        sections(output)["DF"].orEmpty().mapNotNull { raw ->
            val p = raw.trim().split(Regex("\\s+"))
            if (p.size < 7) return@mapNotNull null
            val percent = p[5].removeSuffix("%").toIntOrNull() ?: return@mapNotNull null
            DiskMount(
                device = p[0],
                mount = p.drop(6).joinToString(" "),
                sizeKb = p[2].toLongOrNull() ?: 0L,
                usedKb = p[3].toLongOrNull() ?: 0L,
                availKb = p[4].toLongOrNull() ?: 0L,
                percent = percent
            )
        }

    fun diskDu(output: String): List<Pair<String, String>> =
        sections(output)["DU"].orEmpty().mapNotNull { raw ->
            val p = raw.trim().split(Regex("\\s+"), limit = 2)
            if (p.size < 2) null else p[1] to p[0]
        }

    fun diskLogs(output: String): List<String> =
        sections(output)["BIGLOGS"].orEmpty().map { it.trim() }.filter { it.isNotEmpty() }

    fun diskExtra(output: String): Map<String, List<String>> {
        val s = sections(output)
        return listOf("INODES", "JOURNAL", "APT", "DOCKER")
            .associateWith { key -> s[key].orEmpty().map { it.trimEnd() }.filter { it.isNotBlank() } }
    }

    fun cleanupCommand(target: String, useSudo: Boolean): String {
        val cmd = when (target) {
            "apt" -> "apt-get clean >/dev/null 2>&1; rm -rf /var/lib/apt/lists/* >/dev/null 2>&1; echo APT_CLEANED"
            "journal" -> "journalctl --vacuum-time=3d >/dev/null 2>&1; echo JOURNAL_VACUUMED"
            "logs" -> "find /var/log -xdev -type f -name '*.gz' -delete 2>/dev/null; find /var/log -xdev -type f -name '*.[0-9]' -mtime +14 -delete 2>/dev/null; echo LOGS_CLEANED"
            "tmp" -> "find /tmp -xdev -type f -mtime +7 -delete 2>/dev/null; find /var/tmp -xdev -type f -mtime +14 -delete 2>/dev/null; echo TMP_CLEANED"
            "docker" -> "(docker system prune -af --volumes >/dev/null 2>&1 || true); echo DOCKER_PRUNED"
            "pipcache" -> "rm -rf /root/.cache/pip /root/.npm/_cacache >/dev/null 2>&1; echo CACHES_CLEANED"
            else -> "echo NOTHING"
        }
        return "export LC_ALL=C; " + SshManager.privileged(cmd, useSudo)
    }

    // ---------- rclone / rsync ----------

    val SYNC_DETECT: String = """
        export LC_ALL=C
        echo "##RCLONE"; (rclone version 2>/dev/null | head -n1 || echo "")
        echo "##RSYNC"; (rsync --version 2>/dev/null | head -n1 || echo "")
        echo "##REMOTES"; (rclone listremotes 2>/dev/null || echo "")
    """.trimIndent()

    fun parseSyncDetect(output: String): Triple<Boolean, Boolean, List<String>> {
        val s = sections(output)
        val rclone = s["RCLONE"].orEmpty().firstOrNull()?.trim().orEmpty().startsWith("rclone", true)
        val rsync = s["RSYNC"].orEmpty().firstOrNull()?.trim().orEmpty().startsWith("rsync", true)
        val remotes = s["REMOTES"].orEmpty().map { it.trim().trimEnd(':') }.filter { it.isNotBlank() }
        return Triple(rclone, rsync, remotes)
    }

    fun syncInstall(useSudo: Boolean): String {
        val inner = "export DEBIAN_FRONTEND=noninteractive; apt-get update -qq >/dev/null 2>&1; " +
            "apt-get install -y rclone rsync >/dev/null 2>&1 || true; " +
            "(rclone version 2>/dev/null | head -n1 || echo rclone-missing); (rsync --version 2>/dev/null | head -n1 || echo rsync-missing)"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    /**
     * Creates or updates an rclone remote non-interactively.
     * provider: "s3" | "b2" | "drive"
     */
    fun rcloneCreate(
        name: String,
        provider: String,
        accessKey: String,
        secretKey: String,
        endpoint: String,
        region: String,
        token: String
    ): String {
        val safe = name.filter { it.isLetterOrDigit() || it in "-_" }.ifBlank { "driveb" }
        val q = { s: String -> SshManager.shQuote(s) }
        val cmd = when (provider) {
            "s3" -> "rclone config create $safe s3 env_auth=false provider=Other " +
                "access_key_id=${q(accessKey.trim())} secret_access_key=${q(secretKey.trim())} " +
                "endpoint=${q(endpoint.trim().ifBlank { "https://s3.amazonaws.com" })} region=${q(region.trim().ifBlank { "us-east-1" })} --non-interactive 2>&1 | tail -n 6"
            "b2" -> "rclone config create $safe b2 account=${q(accessKey.trim())} key=${q(secretKey.trim())} --non-interactive 2>&1 | tail -n 6"
            "drive" -> "rclone config create $safe drive scope=drive config_is_local=false token=${q(token.trim())} --non-interactive 2>&1 | tail -n 6"
            else -> "echo UNKNOWN_PROVIDER"
        }
        return "export LC_ALL=C; $cmd"
    }

    fun rcloneDeleteRemote(name: String): String {
        val safe = name.filter { it.isLetterOrDigit() || it in "-_" }
        return "export LC_ALL=C; rclone config delete ${SshManager.shQuote(safe)} 2>&1 | tail -n 4; echo DONE"
    }

    /** Runs an rclone sync/copy. mode = "sync" (mirrors) or "copy" (adds only). */
    fun rcloneSync(src: String, remote: String, dest: String, mode: String, dryRun: Boolean): String {
        val safeRemote = remote.filter { it.isLetterOrDigit() || it in "-_" }
        val target = "$safeRemote:${dest.trim().trimStart('/')}"
        val op = if (mode == "sync") "sync" else "copy"
        val dry = if (dryRun) " --dry-run" else ""
        return "export LC_ALL=C; rclone $op${dry} --log-level INFO --stats-one-line --transfers 4 " +
            "${SshManager.shQuote(src)} ${SshManager.shQuote(target)} 2>&1 | tail -n 25"
    }

    /** rsync between local paths or to a remote host using the server's own SSH key. */
    fun rsyncRun(src: String, dest: String, delete: Boolean, dryRun: Boolean, useSudo: Boolean): String {
        val flags = "-a --info=stats1" + (if (delete) " --delete" else "") + (if (dryRun) " --dry-run" else "")
        val inner = "rsync $flags ${SshManager.shQuote(src)} ${SshManager.shQuote(dest)} 2>&1 | tail -n 25"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    // ---------- Server-side archives ----------

    private fun safeArchiveEntry(name: String): String =
        name.trim().trim('/').ifBlank { "." }.let { if (it == ".." || it.contains("../")) "." else it }

    /**
     * Compresses [names] (entries inside [dir]) into [outName] inside [dir].
     * format: "zip" | "tar.gz" | "tar"
     */
    fun archiveCreate(dir: String, names: List<String>, outName: String, format: String, useSudo: Boolean): String {
        val d = dir.ifBlank { "/" }
        val entries = names.map { safeArchiveEntry(it) }.filter { it.isNotBlank() }
        if (entries.isEmpty()) return "echo 'Nothing selected'"
        val out = outName.filter { it.isLetterOrDigit() || it in "._-" }.ifBlank { "archive" }
        val quotedEntries = entries.joinToString(" ") { SshManager.shQuote(it) }
        val qd = SshManager.shQuote(d)
        val inner = when (format) {
            "zip" -> "cd $qd && (command -v zip >/dev/null 2>&1 || (export DEBIAN_FRONTEND=noninteractive; apt-get install -y zip >/dev/null 2>&1 || true)) && " +
                "zip -rq ${SshManager.shQuote("$out.zip")} $quotedEntries 2>&1 | tail -n 10; ls -lh ${SshManager.shQuote("$out.zip")} 2>&1"
            "tar" -> "cd $qd && tar -cf ${SshManager.shQuote("$out.tar")} $quotedEntries 2>&1 | tail -n 10; ls -lh ${SshManager.shQuote("$out.tar")} 2>&1"
            else -> "cd $qd && tar -czf ${SshManager.shQuote("$out.tar.gz")} $quotedEntries 2>&1 | tail -n 10; ls -lh ${SshManager.shQuote("$out.tar.gz")} 2>&1"
        }
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    /** Extracts an archive into its own directory. */
    fun archiveExtract(archivePath: String, useSudo: Boolean): String {
        val full = archivePath.trim()
        if (full.isBlank()) return "echo 'No archive'"
        val qFile = SshManager.shQuote(full)
        val qDir = SshManager.shQuote(full.substringBeforeLast('/', "").ifBlank { "/" })
        val lower = full.lowercase()
        val tool = when {
            lower.endsWith(".zip") -> "unzip -o $qFile -d $qDir 2>&1 | tail -n 10"
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> "tar -xzf $qFile -C $qDir 2>&1 | tail -n 10"
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> "tar -xjf $qFile -C $qDir 2>&1 | tail -n 10"
            lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> "tar -xJf $qFile -C $qDir 2>&1 | tail -n 10"
            lower.endsWith(".tar") -> "tar -xf $qFile -C $qDir 2>&1 | tail -n 10"
            lower.endsWith(".gz") -> "gunzip -f -k $qFile 2>&1 | tail -n 10"
            lower.endsWith(".rar") -> "(command -v unrar >/dev/null 2>&1 && unrar x -o+ $qFile $qDir/ 2>&1 || (apt-get install -y unrar-free >/dev/null 2>&1 && unrar x -o+ $qFile $qDir/ 2>&1)) | tail -n 10"
            lower.endsWith(".7z") -> "(command -v 7z >/dev/null 2>&1 || apt-get install -y p7zip-full >/dev/null 2>&1); 7z x -y $qFile -o$qDir 2>&1 | tail -n 10"
            else -> "echo 'Unsupported archive format'"
        }
        val inner = "mkdir -p $qDir; $tool; echo EXTRACT_DONE"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    /** Lists archive contents (used to preview before extracting). */
    fun archiveList(archivePath: String): String {
        val full = archivePath.trim()
        val qFile = SshManager.shQuote(full)
        val lower = full.lowercase()
        val cmd = when {
            lower.endsWith(".zip") -> "unzip -l $qFile 2>&1 | head -n 40"
            lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz") || lower.endsWith(".tar.bz2") || lower.endsWith(".tar.xz") -> "tar -tf $qFile 2>&1 | head -n 40"
            else -> "echo 'Unsupported archive format'"
        }
        return "export LC_ALL=C; $cmd"
    }

    /** Archive formats supported by the app for server-side creation. */
    val ARCHIVE_FORMATS: List<Pair<String, String>> = listOf(
        "zip" to "ZIP",
        "tar.gz" to "TAR.GZ",
        "tar" to "TAR"
    )

    // ##END
}
