package ir.driveb.app.vps

import ir.driveb.app.data.remote.RemotePaths

/** Parsed snapshot of the live server overview. */
data class VpsOverview(
    val hostname: String = "",
    val kernel: String = "",
    val osName: String = "",
    val cpuPercent: Double = 0.0,
    val cpuCores: Int = 0,
    val memTotalKb: Long = 0L,
    val memAvailableKb: Long = 0L,
    val swapTotalKb: Long = 0L,
    val swapFreeKb: Long = 0L,
    val load1: Double = 0.0,
    val load5: Double = 0.0,
    val load15: Double = 0.0,
    val uptimeSeconds: Long = 0L,
    val diskTotalKb: Long = 0L,
    val diskUsedKb: Long = 0L,
    val diskFreeKb: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L
) {
    val memUsedKb: Long get() = (memTotalKb - memAvailableKb).coerceAtLeast(0L)
    val memPercent: Float
        get() = if (memTotalKb > 0) (memUsedKb.toDouble() / memTotalKb).toFloat().coerceIn(0f, 1f) else 0f
    val diskPercent: Float
        get() = if (diskTotalKb > 0) (diskUsedKb.toDouble() / diskTotalKb).toFloat().coerceIn(0f, 1f) else 0f
}

data class VpsProcess(
    val pid: Int,
    val user: String,
    val cpu: Double,
    val memory: Double,
    val rssKb: Long,
    val command: String
)

data class VpsService(val name: String, val state: String) {
    val active: Boolean get() = state == "active" || state == "reloading" || state == "activating"
}

data class VpsLogFile(val name: String, val size: Long)

data class VpsUser(val name: String, val home: String, val shell: String)

data class VpsHealthSection(val title: String, val body: String)

data class VpsHealth(
    val sections: List<VpsHealthSection> = emptyList(),
    val pendingUpdates: Int = 0,
    val openPorts: Int = 0
)

data class DiskEntry(val path: String, val sizeKb: Long)

/** One listening socket from `ss -tulpn` / `netstat -tulpn`. */
data class VpsPort(
    val protocol: String,
    val address: String,
    val port: String,
    val process: String = ""
)

/** One network interface from `/proc/net/dev`. */
data class VpsNetInterface(val name: String, val rxBytes: Long, val txBytes: Long)

/** Command builders and output parsers for the SSH server panel. */
object VpsCommands {

    val OVERVIEW: String = run {
        val d = "$"
        """
        export LC_ALL=C
        echo "##HOST"
        (hostname 2>/dev/null || uname -n) | head -n1
        uname -sr 2>/dev/null
        (grep -h '^PRETTY_NAME=' /etc/os-release 2>/dev/null | head -n1 | cut -d= -f2- | tr -d '"')
        echo "##CPU"
        T1=${d}(awk '/^cpu /{print ${d}2+${d}3+${d}4+${d}5+${d}6+${d}7+${d}8, ${d}5+${d}6; exit}' /proc/stat 2>/dev/null)
        sleep 0.5
        T2=${d}(awk '/^cpu /{print ${d}2+${d}3+${d}4+${d}5+${d}6+${d}7+${d}8, ${d}5+${d}6; exit}' /proc/stat 2>/dev/null)
        echo "${d}T1 ${d}T2" | awk '{t=${d}3+${d}4-${d}1-${d}2; i=${d}4-${d}2; if(t>0) printf "%.1f", 100*(t-i)/t; else print "0"}'
        grep -c '^processor' /proc/cpuinfo 2>/dev/null || nproc 2>/dev/null
        echo "##MEM"
        grep -E '^(MemTotal|MemAvailable|MemFree|SwapTotal|SwapFree):' /proc/meminfo 2>/dev/null
        echo "##LOAD"
        cat /proc/loadavg 2>/dev/null
        echo "##UPTIME"
        cut -d' ' -f1 /proc/uptime 2>/dev/null
        echo "##DISK"
        df -Pk / 2>/dev/null | tail -n1
        echo "##NET"
        awk -F'[: ]+' 'NR>2 && ${d}2!="lo" {rx+=${d}3; tx+=${d}11} END {print rx+0, tx+0}' /proc/net/dev 2>/dev/null
        """.trimIndent()
    }

    val PROCESSES: String = """
        export LC_ALL=C
        ps -eo pid,user,pcpu,pmem,rss,args --sort=-pcpu 2>/dev/null | head -n 45
    """.trimIndent()

    val SERVICES: String = """
        export LC_ALL=C
        echo "##COMMON"
        for s in nginx apache2 httpd mysql mariadb postgresql redis-server docker ssh sshd fail2ban php-fpm php8.4-fpm php8.3-fpm php8.2-fpm php8.1-fpm php8.0-fpm caddy; do
          if systemctl list-unit-files "${'$'}s.service" 2>/dev/null | grep -q "^${'$'}s.service"; then
            echo "${'$'}s|${'$'}(systemctl is-active "${'$'}s" 2>/dev/null)"
          fi
        done
        echo "##ALL"
        systemctl list-units --type=service --state=running --no-pager --no-legend --plain 2>/dev/null | awk '{print ${'$'}1}' | head -n 80
    """.trimIndent()

    val LOG_FILES: String = """
        export LC_ALL=C
        find /var/log -maxdepth 1 -type f -printf '%f|%s\n' 2>/dev/null | head -n 60
    """.trimIndent()

    fun journalCommand(unit: String): String =
        "export LC_ALL=C; (journalctl -u ${SshManager.shQuote(unit)} -n 250 --no-pager -o short-iso 2>/dev/null || tail -n 250 /var/log/syslog 2>/dev/null)"

    fun tailFileCommand(path: String): String =
        "export LC_ALL=C; tail -n 300 -- ${SshManager.shQuote(path)} 2>&1"

    val FIREWALL: String = """
        export LC_ALL=C
        echo "##UFW"
        (sudo -n ufw status numbered 2>/dev/null || ufw status numbered 2>/dev/null)
        echo "##IPT"
        (sudo -n iptables -S INPUT 2>/dev/null || iptables -S INPUT 2>/dev/null) | head -n 80
        echo "##F2B"
        (sudo -n fail2ban-client status 2>/dev/null || fail2ban-client status 2>/dev/null) | head -n 40
    """.trimIndent()

    val USERS: String = """
        export LC_ALL=C
        getent passwd 2>/dev/null | awk -F: '${'$'}3>=1000 && ${'$'}3<65534 {print ${'$'}1"|"${'$'}6"|"${'$'}7}' | head -n 50
    """.trimIndent()

    fun authorizedKeysCommand(home: String): String {
        val q = SshManager.shQuote(home)
        return "export LC_ALL=C; if [ -r $q/.ssh/authorized_keys ]; then cat $q/.ssh/authorized_keys; else sudo -n cat $q/.ssh/authorized_keys 2>/dev/null; fi"
    }

    fun addAuthorizedKeyCommand(home: String, key: String, useSudo: Boolean): String {
        val q = SshManager.shQuote(home)
        val k = SshManager.shQuote(key.trim())
        val inner = "mkdir -p $q/.ssh && chmod 700 $q/.ssh && printf '%s\\n' $k >> $q/.ssh/authorized_keys && chmod 600 $q/.ssh/authorized_keys && echo OK"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    fun removeAuthorizedKeyCommand(home: String, line: String, useSudo: Boolean): String {
        val q = SshManager.shQuote(home)
        val inner = "grep -vxF -- ${SshManager.shQuote(line)} $q/.ssh/authorized_keys > $q/.ssh/authorized_keys.tmp && mv $q/.ssh/authorized_keys.tmp $q/.ssh/authorized_keys && chmod 600 $q/.ssh/authorized_keys && echo OK"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    fun serviceAction(unit: String, action: String, useSudo: Boolean): String {
        val safeUnit = unit.filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' || it == '@' }
        val safeAction = when (action) {
            "start", "stop", "restart", "reload", "enable", "disable" -> action
            else -> "status"
        }
        return "export LC_ALL=C; " + SshManager.privileged("systemctl $safeAction $safeUnit", useSudo) + " 2>&1 | head -n 20; systemctl is-active $safeUnit 2>/dev/null"
    }

    fun killProcess(pid: Int, useSudo: Boolean): String =
        "export LC_ALL=C; " + SshManager.privileged("kill -9 $pid", useSudo) + " 2>&1 && echo KILLED"

    val CRON: String = "export LC_ALL=C; crontab -l 2>/dev/null || echo ''"

    fun addCron(line: String, useSudo: Boolean): String {
        val l = SshManager.shQuote(line.trim())
        val inner = "(crontab -l 2>/dev/null; printf '%s\\n' $l) | crontab - && echo OK"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    fun deleteCron(line: String, useSudo: Boolean): String {
        val l = SshManager.shQuote(line)
        val inner = "crontab -l 2>/dev/null | grep -vxF -- $l | crontab - && echo OK"
        return "export LC_ALL=C; " + SshManager.privileged(inner, useSudo)
    }

    fun mysqlCommand(user: String, password: String, database: String, sql: String): String {
        val dbPart = if (database.isBlank()) "" else " -D " + SshManager.shQuote(database)
        val env = "MYSQL_PWD=" + SshManager.shQuote(password)
        val sqlPart = SshManager.shQuote(sql.trim().removeSuffix(";") + ";")
        return "export LC_ALL=C; $env mysql --connect-timeout=6 -B -u ${SshManager.shQuote(user)}$dbPart -e $sqlPart 2>&1 | head -n 300"
    }

    val HEALTH: String = """
        export LC_ALL=C
        echo "##OS"; (lsb_release -ds 2>/dev/null || head -n1 /etc/issue 2>/dev/null); uname -srm
        echo "##UPTIME"; uptime 2>/dev/null
        echo "##PHP"; php -v 2>/dev/null | head -n1
        echo "##NODE"; node -v 2>/dev/null
        echo "##NGINX"; nginx -v 2>&1 | head -n1
        echo "##APACHE"; apache2 -v 2>/dev/null | head -n1
        echo "##MYSQL"; mysql --version 2>/dev/null | head -n1
        echo "##DOCKER"; docker --version 2>/dev/null | head -n1
        echo "##MEM"; free -h 2>/dev/null
        echo "##DISK"; df -h 2>/dev/null | head -n 12
        echo "##PORTS"; (ss -tulpn 2>/dev/null || netstat -tulpn 2>/dev/null) | head -n 50
        echo "##UPDATES"; (apt list --upgradable 2>/dev/null | tail -n +2 | head -n 80)
    """.trimIndent()

    val PORTS: String = "export LC_ALL=C; (ss -tulpnH 2>/dev/null || netstat -tulpn 2>/dev/null) | head -n 120"

    val NETWORK: String = "export LC_ALL=C; cat /proc/net/dev 2>/dev/null"

    fun diskUsage(path: String): String =
        "export LC_ALL=C; du -xk --max-depth=1 -- ${SshManager.shQuote(path)} 2>/dev/null | sort -n | tail -n 40"

    fun largeFiles(path: String, minSizeMb: Int = 50): String =
        "export LC_ALL=C; find ${SshManager.shQuote(path)} -xdev -type f -size +${minSizeMb.coerceAtLeast(1)}M -printf '%s|%p\\n' 2>/dev/null | sort -n | tail -n 30"

    fun grepContent(pattern: String, path: String): String =
        "export LC_ALL=C; grep -rInI -m 5 --exclude-dir=.git --exclude-dir=node_modules --exclude-dir=vendor -- ${SshManager.shQuote(pattern)} ${SshManager.shQuote(path)} 2>/dev/null | head -n 120"

    // ---------- Parsers ----------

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

    private fun Map<String, List<String>>.firstValue(key: String): String =
        this[key]?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    private fun parseKb(line: String): Long =
        line.substringAfter(':').trim().substringBefore(' ').trim().toLongOrNull() ?: 0L

    fun parseOverview(output: String): VpsOverview {
        val s = sections(output)
        val host = s["HOST"].orEmpty().filter { it.isNotBlank() }.map { it.trim() }
        val cpu = s["CPU"].orEmpty().filter { it.isNotBlank() }.map { it.trim() }
        val memLines = s["MEM"].orEmpty()
        fun mem(key: String) = memLines.firstOrNull { it.startsWith("$key:") }?.let { parseKb(it) } ?: 0L
        val loadParts = (s["LOAD"]?.firstOrNull() ?: "").trim().split(Regex("\\s+"))
        val uptime = s["UPTIME"]?.firstOrNull()?.trim()?.toDoubleOrNull() ?: 0.0
        val diskParts = (s["DISK"]?.firstOrNull() ?: "").trim().split(Regex("\\s+"))
        val netParts = (s["NET"]?.firstOrNull() ?: "").trim().split(Regex("\\s+"))
        return VpsOverview(
            hostname = host.getOrNull(0).orEmpty(),
            kernel = host.getOrNull(1).orEmpty(),
            osName = host.getOrNull(2).orEmpty().ifBlank { host.getOrNull(0).orEmpty() },
            cpuPercent = cpu.getOrNull(0)?.toDoubleOrNull() ?: 0.0,
            cpuCores = cpu.getOrNull(1)?.toIntOrNull() ?: 0,
            memTotalKb = mem("MemTotal"),
            memAvailableKb = if (mem("MemAvailable") > 0) mem("MemAvailable") else mem("MemFree"),
            swapTotalKb = mem("SwapTotal"),
            swapFreeKb = mem("SwapFree"),
            load1 = loadParts.getOrNull(0)?.toDoubleOrNull() ?: 0.0,
            load5 = loadParts.getOrNull(1)?.toDoubleOrNull() ?: 0.0,
            load15 = loadParts.getOrNull(2)?.toDoubleOrNull() ?: 0.0,
            uptimeSeconds = uptime.toLong(),
            diskTotalKb = diskParts.getOrNull(1)?.toLongOrNull() ?: 0L,
            diskUsedKb = diskParts.getOrNull(2)?.toLongOrNull() ?: 0L,
            diskFreeKb = diskParts.getOrNull(3)?.toLongOrNull() ?: 0L,
            rxBytes = netParts.getOrNull(0)?.toLongOrNull() ?: 0L,
            txBytes = netParts.getOrNull(1)?.toLongOrNull() ?: 0L
        )
    }

    fun parseProcesses(output: String): List<VpsProcess> {
        val regex = Regex("^\\s*(\\d+)\\s+(\\S+)\\s+([\\d.]+)\\s+([\\d.]+)\\s+(\\d+)\\s+(.*)$")
        val list = ArrayList<VpsProcess>()
        for (line in output.lineSequence()) {
            val m = regex.matchEntire(line) ?: continue
            list.add(
                VpsProcess(
                    pid = m.groupValues[1].toIntOrNull() ?: continue,
                    user = m.groupValues[2],
                    cpu = m.groupValues[3].toDoubleOrNull() ?: 0.0,
                    memory = m.groupValues[4].toDoubleOrNull() ?: 0.0,
                    rssKb = m.groupValues[5].toLongOrNull() ?: 0L,
                    command = m.groupValues[6].trim()
                )
            )
        }
        return list
    }

    fun parseServices(output: String): Pair<List<VpsService>, List<String>> {
        val s = sections(output)
        val common = s["COMMON"].orEmpty().mapNotNull { line ->
            val idx = line.indexOf('|')
            if (idx <= 0) null else VpsService(line.substring(0, idx).trim(), line.substring(idx + 1).trim())
        }
        val all = s["ALL"].orEmpty().map { it.trim().removeSuffix(".service") }.filter { it.isNotBlank() }
        return common to all
    }

    fun parseLogFiles(output: String): List<VpsLogFile> =
        output.lineSequence().mapNotNull { line ->
            val idx = line.lastIndexOf('|')
            if (idx <= 0) return@mapNotNull null
            val name = line.substring(0, idx).trim()
            val size = line.substring(idx + 1).trim().toLongOrNull() ?: 0L
            if (name.isEmpty()) null else VpsLogFile(name, size)
        }.toList()

    fun parseUsers(output: String): List<VpsUser> =
        output.lineSequence().mapNotNull { line ->
            val parts = line.trim().split('|')
            if (parts.size < 3) return@mapNotNull null
            VpsUser(parts[0], parts[1], parts[2])
        }.toList()

    fun splitLines(text: String): List<String> = text.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.toList()

    fun parseHealth(output: String): VpsHealth {
        val s = sections(output)
        val titles = listOf(
            "OS", "UPTIME", "PHP", "NODE", "NGINX", "APACHE", "MYSQL", "DOCKER",
            "MEM", "DISK", "PORTS", "UPDATES"
        )
        val sectionsList = titles.mapNotNull { key ->
            val body = s[key].orEmpty().map { it.trimEnd() }.filter { it.isNotBlank() }.joinToString("\n")
            if (body.isBlank()) null else VpsHealthSection(key, body)
        }
        val updates = s["UPDATES"].orEmpty().count { it.isNotBlank() }
        val ports = s["PORTS"].orEmpty().count { line ->
            line.isNotBlank() && (line.contains("LISTEN") || line.contains("UNCONN") || line.contains("udp") || line.contains("tcp"))
        }
        return VpsHealth(sectionsList, updates, ports)
    }

    fun parseDiskUsage(output: String): List<DiskEntry> =
        output.lineSequence().mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val idx = trimmed.indexOfFirst { it == ' ' || it == '\t' }
            if (idx <= 0) return@mapNotNull null
            val size = trimmed.substring(0, idx).toLongOrNull() ?: return@mapNotNull null
            DiskEntry(trimmed.substring(idx).trim(), size)
        }.toList()

    fun parseLargeFiles(output: String): List<DiskEntry> =
        output.lineSequence().mapNotNull { line ->
            val idx = line.indexOf('|')
            if (idx <= 0) return@mapNotNull null
            val bytes = line.substring(0, idx).trim().toLongOrNull() ?: return@mapNotNull null
            DiskEntry(line.substring(idx + 1).trim(), bytes / 1024L)
        }.toList()

    fun parsePorts(output: String): List<VpsPort> {
        val seen = HashSet<String>()
        val list = ArrayList<VpsPort>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val lower = line.lowercase()
            if (lower.startsWith("proto") || lower.startsWith("netid") || lower.startsWith("active")) continue
            val tokens = line.split(Regex("\\s+"))
            if (tokens.size < 5) continue
            val proto = tokens[0].lowercase().removeSuffix("6")
            if (proto != "tcp" && proto != "udp") continue
            // ss:  tcp LISTEN 0 511 0.0.0.0:80 0.0.0.0:* users:(("nginx",pid=1,fd=6))
            // netstat: tcp 0 0 0.0.0.0:80 0.0.0.0:* LISTEN 123/nginx
            val isNetstat = tokens[1].toIntOrNull() != null
            if (!isNetstat && tokens[1].uppercase() != "LISTEN" && tokens[1].uppercase() != "UNCONN") continue
            if (isNetstat && tokens.none { it.equals("LISTEN", ignoreCase = true) }) continue
            val localIdx = if (isNetstat) 3 else 4
            val local = tokens.getOrNull(localIdx) ?: continue
            if (!local.contains(':')) continue
            val port = local.substringAfterLast(':').trim()
            if (port.isEmpty() || port.toIntOrNull() == null) continue
            val address = local.substringBeforeLast(':').trim().ifEmpty { "*" }
            var process = ""
            val quoted = Regex("\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
            if (quoted != null) {
                process = quoted
            } else if (isNetstat) {
                val procToken = tokens.getOrNull(tokens.size - 1).orEmpty()
                if (procToken.contains('/')) process = procToken.substringAfter('/')
            } else {
                val users = line.indexOf("users:(")
                if (users >= 0) {
                    val open = line.indexOf('(', users + 7)
                    process = line.substring(open.coerceAtLeast(users) + 1).substringBefore(')').trim()
                }
            }
            val key = "$proto|$address|$port|$process"
            if (seen.add(key)) list.add(VpsPort(proto, address, port, process.trim()))
        }
        return list
    }

    fun parseNet(output: String): List<VpsNetInterface> {
        val list = ArrayList<VpsNetInterface>()
        for (raw in output.lineSequence()) {
            val line = raw.trim()
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val name = line.substring(0, colon).trim()
            if (name.isEmpty() || name.contains('|')) continue
            val parts = line.substring(colon + 1).trim().split(Regex("\\s+"))
            if (parts.size < 10) continue
            val rx = parts[0].toLongOrNull() ?: continue
            val tx = parts[8].toLongOrNull() ?: continue
            if (list.none { it.name == name }) list.add(VpsNetInterface(name, rx, tx))
        }
        return list
    }

    /**
     * Parse a `tail`/`journalctl` output plus its exit code and return a readable error
     * when the file could not be read.
     */
    fun logOutput(result: SshResult): String {
        val text = result.text
        return if (text.isBlank()) "—" else text
    }

    fun joinRemote(parent: String, name: String): String = RemotePaths.join(parent, name)
}
