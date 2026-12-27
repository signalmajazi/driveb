package ir.driveb.app.vps

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.driveb.app.App
import ir.driveb.app.i18n.tr
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.tools.ServerStats
import ir.driveb.app.tools.ToolSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TerminalEntry(
    val command: String,
    val output: String,
    val ok: Boolean = true
)

data class VpsUiState(
    val serverId: Long = 0L,
    val server: ServerConfig? = null,
    val ready: Boolean = false,
    val busyLabel: String? = null,
    val message: String? = null,
    val overview: VpsOverview? = null,
    val overviewUpdatedAt: Long = 0L,
    val overviewError: String? = null,
    val processes: List<VpsProcess> = emptyList(),
    val services: List<VpsService> = emptyList(),
    val runningServices: List<String> = emptyList(),
    val logFiles: List<VpsLogFile> = emptyList(),
    val logTitle: String = "",
    val logText: String = "",
    val firewallText: String = "",
    val users: List<VpsUser> = emptyList(),
    val keysHome: String = "",
    val keys: List<String> = emptyList(),
    val cron: List<String> = emptyList(),
    val sqlResult: String = "",
    val health: VpsHealth? = null,
    val healthRaw: String = "",
    val diskEntries: List<DiskEntry> = emptyList(),
    val largeFiles: List<DiskEntry> = emptyList(),
    val grepResult: String = "",
    val grepQuery: String = "",
    val ports: List<VpsPort> = emptyList(),
    val portsLoaded: Boolean = false,
    val netIfaces: List<VpsNetInterface> = emptyList(),
    val netRxBps: Long = 0L,
    val netTxBps: Long = 0L,
    val netLoaded: Boolean = false,
    val terminal: List<TerminalEntry> = emptyList(),
    val terminalHistory: List<String> = emptyList()
)

class VpsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App
    private val _state = MutableStateFlow(VpsUiState())
    val state: StateFlow<VpsUiState> = _state.asStateFlow()

    private var refreshJob: Job? = null
    private val prefs = application.getSharedPreferences("driveb_vps_terminal", Context.MODE_PRIVATE)

    fun init(serverId: Long) {
        if (_state.value.ready && _state.value.serverId == serverId) return
        _state.value = VpsUiState(
            serverId = serverId,
            terminalHistory = loadHistory(),
            busyLabel = tr("Connecting...", "در حال اتصال...")
        )
        viewModelScope.launch {
            val server = runCatching { app.serverRepository.get(serverId) }.getOrNull()
            if (server == null) {
                _state.update { it.copy(ready = false, busyLabel = null, overviewError = tr("Server not found", "سرور پیدا نشد")) }
                return@launch
            }
            _state.update { it.copy(server = server, ready = true, busyLabel = null) }
            refreshOverview()
            loadServices()
        }
    }

    private fun currentConfig(): ServerConfig? = _state.value.server

    private fun message(text: String) = _state.update { it.copy(message = text) }
    fun clearMessage() = _state.update { it.copy(message = null) }

    private fun action(label: String, block: suspend (ServerConfig) -> Unit) {
        val config = currentConfig()
        if (config == null) {
            message(tr("Server is not ready", "سرور آماده نیست"))
            return
        }
        if (_state.value.busyLabel != null) return
        _state.update { it.copy(busyLabel = label) }
        viewModelScope.launch {
            try {
                block(config)
            } catch (e: Exception) {
                message(e.message ?: tr("Operation failed", "عملیات ناموفق بود"))
            } finally {
                _state.update { it.copy(busyLabel = null) }
            }
        }
    }

    // ---------- Live overview ----------

    fun startOverviewAutoRefresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            while (true) {
                refreshOverview(quiet = true)
                kotlinx.coroutines.delay(5000L)
            }
        }
    }

    fun stopOverviewAutoRefresh() {
        refreshJob?.cancel()
        refreshJob = null
    }

    fun refreshOverview(quiet: Boolean = false) {
        val config = currentConfig() ?: return
        if (_state.value.busyLabel != null && !quiet) return
        viewModelScope.launch {
            val result = SshManager.exec(config, VpsCommands.OVERVIEW, 15000)
            if (result.error != null && result.output.isBlank()) {
                if (!quiet) _state.update { it.copy(overviewError = result.error, busyLabel = null) }
                return@launch
            }
            val overview = runCatching { VpsCommands.parseOverview(result.output) }.getOrNull()
            _state.update {
                it.copy(
                    overview = overview,
                    overviewUpdatedAt = System.currentTimeMillis(),
                    overviewError = null
                )
            }
            // Keep the last snapshot so the home-screen widget and the health dashboard
            // can show it instantly without opening the panel.
            if (overview != null) {
                val snapshot = withContext(Dispatchers.IO) {
                    runCatching { ServerStats.fromOverview(config, overview) }.getOrNull()
                }
                if (snapshot != null) {
                    runCatching { withContext(Dispatchers.IO) { ToolSettings.saveStats(getApplication(), snapshot) } }
                }
            }
        }
    }

    // ---------- Listening ports & live network ----------

    fun loadPorts() {
        action(tr("Loading open ports...", "در حال دریافت پورت‌های باز...")) { config ->
            val result = SshManager.exec(config, VpsCommands.PORTS, 20000)
            val ports = VpsCommands.parsePorts(result.output)
            _state.update { it.copy(ports = ports, portsLoaded = true) }
            if (ports.isEmpty()) message(result.text.ifBlank { tr("No listening ports reported", "پورتی گزارش نشد") })
        }
    }

    /** Reads /proc/net/dev twice, one second apart, to compute the live transfer rate. */
    fun loadNetwork() {
        action(tr("Reading network traffic...", "در حال خواندن ترافیک شبکه...")) { config ->
            val first = SshManager.exec(config, VpsCommands.NETWORK, 15000)
            val before = VpsCommands.parseNet(first.output)
            val t1 = System.nanoTime()
            kotlinx.coroutines.delay(1000L)
            val second = SshManager.exec(config, VpsCommands.NETWORK, 15000)
            val after = VpsCommands.parseNet(second.output)
            val t2 = System.nanoTime()
            val (rx1, tx1) = ServerStats.netTotal(before)
            val (rx2, tx2) = ServerStats.netTotal(after)
            val elapsed = ((t2 - t1) / 1_000_000_000.0).coerceAtLeast(0.2)
            val rxRate = ((rx2 - rx1).coerceAtLeast(0L) / elapsed).toLong()
            val txRate = ((tx2 - tx1).coerceAtLeast(0L) / elapsed).toLong()
            _state.update {
                it.copy(
                    netIfaces = after,
                    netRxBps = rxRate,
                    netTxBps = txRate,
                    netLoaded = after.isNotEmpty()
                )
            }
            if (after.isEmpty()) message(second.text.ifBlank { tr("No network data reported", "اطلاعات شبکه گزارش نشد") })
        }
    }

    // ---------- Terminal ----------

    private fun loadHistory(): List<String> =
        prefs.getString("history", "")?.split('\u0000')?.filter { it.isNotBlank() }?.takeLast(80) ?: emptyList()

    private fun saveHistory(list: List<String>) {
        runCatching { prefs.edit().putString("history", list.takeLast(80).joinToString("\u0000")).apply() }
    }

    fun runTerminal(command: String) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        val config = currentConfig() ?: return
        val history = (_state.value.terminalHistory + trimmed).distinct().takeLast(80)
        saveHistory(history)
        _state.update { it.copy(terminalHistory = history, busyLabel = tr("Running command...", "در حال اجرای دستور...")) }
        viewModelScope.launch {
            val result = SshManager.exec(config, trimmed, 60000)
            val entry = TerminalEntry(
                command = trimmed,
                output = result.text.ifBlank { if (result.exitCode == 0) "" else tr("(no output)", "(خروجی ندارد)") },
                ok = result.error == null
            )
            _state.update {
                it.copy(
                    terminal = (it.terminal + entry).takeLast(200),
                    busyLabel = null
                )
            }
        }
    }

    fun clearTerminal() = _state.update { it.copy(terminal = emptyList()) }

    // ---------- Processes ----------

    fun loadProcesses() {
        action(tr("Loading processes...", "در حال دریافت پروسه‌ها...")) { config ->
            val result = SshManager.exec(config, VpsCommands.PROCESSES, 20000)
            val list = if (result.output.isNotBlank()) VpsCommands.parseProcesses(result.output) else emptyList()
            _state.update { it.copy(processes = list) }
            if (list.isEmpty()) message(result.text.ifBlank { tr("No processes found", "پروسه‌ای یافت نشد") })
        }
    }

    fun killProcess(pid: Int, useSudo: Boolean) {
        action(tr("Stopping process...", "در حال بستن پروسه...")) { config ->
            val result = SshManager.exec(config, VpsCommands.killProcess(pid, useSudo), 15000)
            message(
                if (result.text.contains("KILLED")) tr("Process $pid stopped", "پروسه $pid بسته شد")
                else result.text.ifBlank { tr("Could not stop the process", "بستن پروسه ناموفق بود") }
            )
            val reload = SshManager.exec(config, VpsCommands.PROCESSES, 20000)
            _state.update { it.copy(processes = VpsCommands.parseProcesses(reload.output)) }
        }
    }

    // ---------- Services ----------

    fun loadServices() {
        action(tr("Loading services...", "در حال دریافت سرویس‌ها...")) { config ->
            val result = SshManager.exec(config, VpsCommands.SERVICES, 25000)
            val (common, all) = VpsCommands.parseServices(result.output)
            _state.update { it.copy(services = common, runningServices = all) }
            if (common.isEmpty() && all.isEmpty()) message(result.text.ifBlank { tr("No services reported", "سرویسی گزارش نشد") })
        }
    }

    fun serviceAction(name: String, action: String, useSudo: Boolean) {
        val label = when (action) {
            "start" -> tr("Starting $name...", "در حال روشن کردن $name...")
            "stop" -> tr("Stopping $name...", "در حال خاموش کردن $name...")
            "restart" -> tr("Restarting $name...", "در حال راه‌اندازی مجدد $name...")
            else -> tr("Updating $name...", "در حال به‌روزرسانی $name...")
        }
        action(label) { config ->
            val result = SshManager.exec(config, VpsCommands.serviceAction(name, action, useSudo), 40000)
            message("$name: ${result.text.lineSequence().lastOrNull { it.isNotBlank() } ?: result.exitCode}")
            val reload = SshManager.exec(config, VpsCommands.SERVICES, 25000)
            val (common, all) = VpsCommands.parseServices(reload.output)
            _state.update { it.copy(services = common, runningServices = all) }
        }
    }

    // ---------- Logs ----------

    fun loadLogs() {
        action(tr("Loading logs...", "در حال دریافت لاگ‌ها...")) { config ->
            val files = SshManager.exec(config, VpsCommands.LOG_FILES, 15000)
            val services = SshManager.exec(config, VpsCommands.SERVICES, 25000)
            val (_, all) = VpsCommands.parseServices(services.output)
            _state.update {
                it.copy(
                    logFiles = VpsCommands.parseLogFiles(files.output),
                    runningServices = all
                )
            }
        }
    }

    fun openJournal(unit: String) {
        action(tr("Reading journal...", "در حال خواندن ژورنال...")) { config ->
            val result = SshManager.exec(config, VpsCommands.journalCommand(unit), 30000)
            _state.update { it.copy(logTitle = "journal: $unit", logText = VpsCommands.logOutput(result)) }
        }
    }

    fun openLogFile(name: String) {
        action(tr("Reading log file...", "در حال خواندن فایل لاگ...")) { config ->
            val path = if (name.startsWith("/")) name else "/var/log/$name"
            val result = SshManager.exec(config, VpsCommands.tailFileCommand(path), 30000)
            _state.update { it.copy(logTitle = name, logText = VpsCommands.logOutput(result)) }
        }
    }

    // ---------- Firewall ----------

    fun loadFirewall() {
        action(tr("Reading firewall...", "در حال خواندن فایروال...")) { config ->
            val result = SshManager.exec(config, VpsCommands.FIREWALL, 30000)
            _state.update { it.copy(firewallText = result.text.ifBlank { "—" }) }
        }
    }

    fun runFirewall(command: String, label: String) {
        action(label) { config ->
            val result = SshManager.exec(config, command, 30000)
            message(result.text.ifBlank { tr("Done", "انجام شد") })
            val reload = SshManager.exec(config, VpsCommands.FIREWALL, 30000)
            _state.update { it.copy(firewallText = reload.text.ifBlank { "—" }) }
        }
    }

    // ---------- Users & SSH keys ----------

    fun loadUsers() {
        action(tr("Loading users...", "در حال دریافت کاربران...")) { config ->
            val result = SshManager.exec(config, VpsCommands.USERS, 15000)
            val users = VpsCommands.parseUsers(result.output)
            _state.update { it.copy(users = users) }
            if (users.isNotEmpty() && _state.value.keysHome.isBlank()) {
                loadKeys(users.first().home, useSudo = false)
            }
        }
    }

    fun loadKeys(home: String, useSudo: Boolean) {
        action(tr("Reading SSH keys...", "در حال خواندن کلیدهای SSH...")) { config ->
            val result = SshManager.exec(config, VpsCommands.authorizedKeysCommand(home), 15000)
            val lines = result.output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
            _state.update { it.copy(keysHome = home, keys = lines) }
        }
    }

    fun addKey(home: String, key: String, useSudo: Boolean) {
        if (key.isBlank()) return
        action(tr("Adding SSH key...", "در حال افزودن کلید SSH...")) { config ->
            val result = SshManager.exec(config, VpsCommands.addAuthorizedKeyCommand(home, key, useSudo), 15000)
            message(if (result.text.contains("OK")) tr("SSH key added", "کلید SSH اضافه شد") else result.text)
            loadKeys(home, useSudo)
        }
    }

    fun removeKey(home: String, line: String, useSudo: Boolean) {
        action(tr("Removing SSH key...", "در حال حذف کلید SSH...")) { config ->
            val result = SshManager.exec(config, VpsCommands.removeAuthorizedKeyCommand(home, line, useSudo), 15000)
            message(if (result.text.contains("OK")) tr("SSH key removed", "کلید SSH حذف شد") else result.text)
            loadKeys(home, useSudo)
        }
    }

    // ---------- Cron ----------

    fun loadCron() {
        action(tr("Loading cron jobs...", "در حال دریافت کارهای کران...")) { config ->
            val result = SshManager.exec(config, VpsCommands.CRON, 15000)
            val lines = result.output.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() && !it.startsWith("#") }.toList()
            _state.update { it.copy(cron = lines) }
        }
    }

    fun addCron(line: String, useSudo: Boolean) {
        if (line.isBlank()) return
        action(tr("Adding cron job...", "در حال افزودن کار کران...")) { config ->
            val result = SshManager.exec(config, VpsCommands.addCron(line, useSudo), 15000)
            message(if (result.text.contains("OK")) tr("Cron job added", "کار کران اضافه شد") else result.text)
            val reload = SshManager.exec(config, VpsCommands.CRON, 15000)
            _state.update { it.copy(cron = reload.output.lineSequence().map { l -> l.trimEnd() }.filter { l -> l.isNotBlank() && !l.startsWith("#") }.toList()) }
        }
    }

    fun deleteCron(line: String, useSudo: Boolean) {
        action(tr("Removing cron job...", "در حال حذف کار کران...")) { config ->
            val result = SshManager.exec(config, VpsCommands.deleteCron(line, useSudo), 15000)
            message(if (result.text.contains("OK")) tr("Cron job removed", "کار کران حذف شد") else result.text)
            val reload = SshManager.exec(config, VpsCommands.CRON, 15000)
            _state.update { it.copy(cron = reload.output.lineSequence().map { l -> l.trimEnd() }.filter { l -> l.isNotBlank() && !l.startsWith("#") }.toList()) }
        }
    }

    // ---------- MySQL ----------

    fun runSql(user: String, password: String, database: String, sql: String) {
        if (sql.isBlank() || user.isBlank()) {
            message(tr("Username and SQL are required", "نام کاربری و دستور SQL لازم است"))
            return
        }
        action(tr("Running query...", "در حال اجرای کوئری...")) { config ->
            val result = SshManager.exec(config, VpsCommands.mysqlCommand(user, password, database, sql), 30000)
            _state.update { it.copy(sqlResult = result.text.ifBlank { "—" }) }
        }
    }

    // ---------- Health, disk, grep ----------

    fun loadHealth() {
        action(tr("Checking server health...", "در حال بررسی سلامت سرور...")) { config ->
            val result = SshManager.exec(config, VpsCommands.HEALTH, 40000)
            val report = runCatching { VpsCommands.parseHealth(result.output) }.getOrNull() ?: VpsHealth()
            _state.update { it.copy(health = report, healthRaw = result.text) }
        }
    }

    fun analyzeDisk(path: String) {
        val target = path.ifBlank { "/" }
        action(tr("Analyzing disk usage...", "در حال تحلیل فضای دیسک...")) { config ->
            val result = SshManager.exec(config, VpsCommands.diskUsage(target), 40000)
            val entries = VpsCommands.parseDiskUsage(result.output).sortedByDescending { it.sizeKb }
            val large = SshManager.exec(config, VpsCommands.largeFiles(target), 40000)
            _state.update {
                it.copy(
                    diskEntries = entries,
                    largeFiles = VpsCommands.parseLargeFiles(large.output).sortedByDescending { e -> e.sizeKb }
                )
            }
            if (entries.isEmpty()) message(result.text.ifBlank { tr("Nothing reported", "چیزی گزارش نشد") })
        }
    }

    fun grepContent(pattern: String, path: String) {
        if (pattern.isBlank()) return
        action(tr("Searching file contents...", "در حال جست‌وجو در محتوای فایل‌ها...")) { config ->
            val result = SshManager.exec(config, VpsCommands.grepContent(pattern, path.ifBlank { "/var/www" }), 40000)
            _state.update {
                it.copy(grepResult = result.text.ifBlank { tr("No matches found", "موردی پیدا نشد") }, grepQuery = pattern)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Sessions are shared between panel visits; drop this server's session so a
        // closed panel does not keep an idle SSH connection open.
        _state.value.serverId.takeIf { it > 0L }?.let { SshManager.disconnect(it) }
    }
}
