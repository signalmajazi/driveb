package ir.driveb.app.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
import ir.driveb.app.util.Format
import ir.driveb.app.vps.SshManager
import ir.driveb.app.vps.VpsCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun MonitorsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(ToolSettings.monitors(context)) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }

    fun reload() { list = ToolSettings.monitors(context) }

    fun save(next: List<MonitorConfig>) {
        ToolSettings.saveMonitors(context, next)
        reload()
    }

    fun checkAll() {
        if (busy) return
        busy = true
        info = tr("Checking...", "در حال بررسی...")
        scope.launch {
            val now = System.currentTimeMillis()
            val next = withContext(Dispatchers.IO) {
                list.map { m ->
                    if (!m.enabled) m
                    else {
                        val r = probeConfirmed(m.url)
                        val updated = applyProbe(m, r, now)
                        val alert = monitorAlert(m, updated)
                        updated.copy(
                            downNotified = when (alert) {
                                MonitorAlert.DOWN -> true
                                MonitorAlert.RECOVERED -> false
                                else -> updated.downNotified
                            }
                        )
                    }
                }
            }
            ToolSettings.saveMonitors(context, next)
            reload()
            busy = false
            info = tr("Check finished", "بررسی تمام شد")
        }
    }

    ToolsPage(
        title = tr("Uptime & SSL monitor", "پایش آپ‌تایم و SSL"),
        onBack = onBack,
        subtitle = tr("Checks run in the background every 15 minutes", "بررسی‌ها هر ۱۵ دقیقه در پس‌زمینه اجرا می‌شوند")
    ) {
        SectionCard {
            Text(tr("Add a site", "افزودن سایت"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            AppTextField(value = name, onValueChange = { name = it }, label = tr("Name (optional)", "نام (اختیاری)"))
            ToolGap(8)
            AppTextField(value = url, onValueChange = { url = it }, label = tr("Address (https://example.com)", "آدرس (https://example.com)"))
            ToolGap(10)
            GradientButton(
                text = tr("Add monitor", "افزودن پایش"),
                onClick = {
                    val clean = NetTools.normalizeUrl(url)
                    val entry = MonitorConfig(
                        id = UUID.randomUUID().toString(),
                        name = name.trim(),
                        url = clean
                    )
                    save(list + entry)
                    name = ""
                    url = ""
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }

        ToolGap(12)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(
                text = if (busy) tr("Checking...", "در حال بررسی...") else tr("Check all now", "بررسی همه الان"),
                onClick = { checkAll() },
                enabled = list.isNotEmpty() && !busy,
                modifier = Modifier.weight(1f)
            )
        }
        info?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ToolGap(10)

        if (list.isEmpty()) {
            EmptyState(
                title = tr("No monitors yet", "هنوز پایشی اضافه نشده"),
                subtitle = tr("Add a website to watch its uptime and SSL certificate", "یک سایت اضافه کنید تا آپ‌تایم و گواهی SSL آن پایش شود"),
                icon = Icons.Rounded.MonitorHeart
            )
        }

        list.forEach { m ->
            SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            m.name.ifBlank { m.url },
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(m.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { save(list.filter { it.id != m.id }) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
                ToolGap(6)
                SwitchRow(
                    title = when {
                        m.networkError -> tr("Network unavailable", "اینترنت در دسترس نیست")
                        m.lastOk -> tr("Up", "در دسترس")
                        else -> tr("Down", "خارج از دسترس")
                    },
                    checked = m.enabled,
                    onCheckedChange = { on -> save(list.map { if (it.id == m.id) it.copy(enabled = on) else it }) },
                    subtitle = when {
                        m.lastCheckedAt == 0L -> tr("Not checked yet", "هنوز بررسی نشده")
                        m.networkError -> tr(
                            "Your connection or DNS failed; the site was not checked",
                            "اتصال یا DNS دستگاه در دسترس نبود؛ وضعیت سایت بررسی نشد"
                        )
                        m.lastOk -> tr("HTTP ${m.lastStatus} • ${m.latencyMs} ms", "HTTP ${m.lastStatus} • ${trNumber(m.latencyMs)} میلی‌ثانیه")
                        m.failCount < MonitorConfig.DOWN_THRESHOLD -> tr(
                            "Connection failed (${m.failCount} of ${MonitorConfig.DOWN_THRESHOLD}), waiting to confirm",
                            "اتصال ناموفق (${trNumber(m.failCount.toLong())} از ${trNumber(MonitorConfig.DOWN_THRESHOLD.toLong())})، در انتظار تأیید"
                        )
                        else -> tr(m.lastError.ifBlank { "Error" }, m.lastError.ifBlank { "خطا" })
                    }
                )
                if (m.lastCheckedAt > 0L) {
                    ToolLine(tr("Last check", "آخرین بررسی"), Format.date(m.lastCheckedAt))
                }
                if (m.certExpiresAt > 0L) {
                    val days = (m.certExpiresAt - System.currentTimeMillis()) / 86_400_000L
                    ToolLine(
                        tr("SSL certificate", "گواهی SSL"),
                        tr("Expires ${Format.date(m.certExpiresAt)} ($days days)", "انقضا ${Format.date(m.certExpiresAt)} (${trNumber(days)} روز)")
                    )
                }
            }
        }
    }
}

@Composable
fun AlertsScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as ir.driveb.app.App
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(ToolSettings.alerts(context)) }
    var selectedServer by remember { mutableStateOf(servers.firstOrNull { it.protocol == ir.driveb.app.model.ProtocolType.SFTP }?.id ?: servers.firstOrNull()?.id ?: -1L) }
    var cpu by remember { mutableStateOf("90") }
    var mem by remember { mutableStateOf("90") }
    var disk by remember { mutableStateOf("90") }
    var busyServer by remember { mutableStateOf(-1L) }
    var info by remember { mutableStateOf<String?>(null) }

    fun save(next: List<ServerAlertConfig>) {
        ToolSettings.saveAlerts(context, next)
        list = ToolSettings.alerts(context)
    }

    fun checkNow(cfg: ServerAlertConfig) {
        if (busyServer > 0L) return
        busyServer = cfg.serverId
        info = null
        scope.launch {
            val server = runCatching { app.serverRepository.get(cfg.serverId) }.getOrNull()
            if (server == null) {
                busyServer = -1L
                return@launch
            }
            val sshConfig = if (server.protocol == ir.driveb.app.model.ProtocolType.SFTP) server
            else server.copy(protocol = ir.driveb.app.model.ProtocolType.SFTP, port = if (server.port == 21 || server.port == 80 || server.port == 443) 22 else server.port)
            val result = withContext(Dispatchers.IO) {
                runCatching { SshManager.exec(sshConfig, VpsCommands.OVERVIEW, 20_000) }.getOrNull()
            }
            if (result == null || !result.ok) {
                info = tr("SSH check failed: ${result?.text?.take(200) ?: "no response"}", "بررسی SSH ناموفق بود: ${result?.text?.take(200) ?: "پاسخی دریافت نشد"}")
                save(list.map { if (it.serverId == cfg.serverId) it.copy(lastCheckAt = System.currentTimeMillis()) else it })
            } else {
                val o = VpsCommands.parseOverview(result.output)
                val cpuV = o.cpuPercent
                val memV = o.memPercent * 100.0
                val diskV = o.diskPercent * 100.0
                save(list.map {
                    if (it.serverId == cfg.serverId) it.copy(
                        lastCheckAt = System.currentTimeMillis(),
                        lastCpu = cpuV,
                        lastMem = memV,
                        lastDisk = diskV
                    ) else it
                })
                info = tr(
                    "CPU ${cpuV.toInt()}% • RAM ${memV.toInt()}% • Disk ${diskV.toInt()}%",
                    "CPU ${cpuV.toInt()}٪ • RAM ${memV.toInt()}٪ • دیسک ${diskV.toInt()}٪"
                )
            }
            busyServer = -1L
        }
    }

    ToolsPage(
        title = tr("Server resource alerts", "هشدار منابع سرور"),
        onBack = onBack,
        subtitle = tr("Checked every 15 minutes; alerts go to notifications, Telegram or Bale if enabled", "هر ۱۵ دقیقه بررسی می‌شود؛ هشدارها به اعلان و در صورت فعال بودن به تلگرام یا بله می‌رود")
    ) {
        SectionCard {
            Text(tr("Add alert", "افزودن هشدار"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            ServerChips(servers = servers, selectedId = selectedServer, onSelect = { selectedServer = it })
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(value = cpu, onValueChange = { cpu = it.filter { ch -> ch.isDigit() }.take(3) }, label = tr("CPU %", "CPU٪"), modifier = Modifier.weight(1f))
                AppTextField(value = mem, onValueChange = { mem = it.filter { ch -> ch.isDigit() }.take(3) }, label = tr("RAM %", "RAM٪"), modifier = Modifier.weight(1f))
                AppTextField(value = disk, onValueChange = { disk = it.filter { ch -> ch.isDigit() }.take(3) }, label = tr("Disk %", "دیسک٪"), modifier = Modifier.weight(1f))
            }
            ToolGap(10)
            GradientButton(
                text = tr("Enable alerts for this server", "فعال‌سازی هشدار برای این سرور"),
                onClick = {
                    val cfg = ServerAlertConfig(
                        serverId = selectedServer,
                        cpuPercent = cpu.toIntOrNull()?.coerceIn(1, 100) ?: 90,
                        memPercent = mem.toIntOrNull()?.coerceIn(1, 100) ?: 90,
                        diskPercent = disk.toIntOrNull()?.coerceIn(1, 100) ?: 90
                    )
                    save(list.filter { it.serverId != selectedServer } + cfg)
                },
                enabled = selectedServer > 0L,
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(10)
        info?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ToolGap(6)
        if (list.isEmpty()) {
            EmptyState(
                title = tr("No server alerts", "هیچ هشداری تنظیم نشده"),
                subtitle = tr("Choose a server and thresholds above", "یک سرور و آستانه‌ها را بالا انتخاب کنید")
            )
        }
        list.forEach { cfg ->
            val server = servers.firstOrNull { it.id == cfg.serverId }
            SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            server?.name?.ifBlank { server.host } ?: tr("Server #${cfg.serverId}", "سرور ${trNumber(cfg.serverId)}"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            tr("Limits: CPU ${cfg.cpuPercent}% • RAM ${cfg.memPercent}% • Disk ${cfg.diskPercent}%", "آستانه‌ها: CPU ${cfg.cpuPercent}٪ • RAM ${cfg.memPercent}٪ • دیسک ${cfg.diskPercent}٪"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { save(list.filter { it.serverId != cfg.serverId }) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
                SwitchRow(
                    title = tr("Enabled", "فعال"),
                    checked = cfg.enabled,
                    onCheckedChange = { on -> save(list.map { if (it.serverId == cfg.serverId) it.copy(enabled = on) else it }) }
                )
                if (cfg.lastCheckAt > 0L) {
                    ToolLine(
                        tr("Last check", "آخرین بررسی"),
                        tr("CPU ${cfg.lastCpu.toInt()}% • RAM ${cfg.lastMem.toInt()}% • Disk ${cfg.lastDisk.toInt()}%", "CPU ${cfg.lastCpu.toInt()}٪ • RAM ${cfg.lastMem.toInt()}٪ • دیسک ${cfg.lastDisk.toInt()}٪")
                    )
                }
                ToolGap(6)
                SoftButton(
                    text = if (busyServer == cfg.serverId) tr("Checking...", "در حال بررسی...") else tr("Check now", "بررسی الان"),
                    onClick = { checkNow(cfg) },
                    enabled = busyServer <= 0L,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
