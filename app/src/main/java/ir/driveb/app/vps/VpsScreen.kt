package ir.driveb.app.vps

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import ir.driveb.app.ui.components.AppAlertDialog as AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
import ir.driveb.app.ui.theme.Teal
import ir.driveb.app.util.Format

private enum class VpsTab(val en: String, val fa: String) {
    OVERVIEW("Overview", "نمای کلی"),
    TERMINAL("Terminal", "ترمینال"),
    SERVICES("Services", "سرویس‌ها"),
    PROCESSES("Processes", "پروسه‌ها"),
    LOGS("Logs", "لاگ‌ها"),
    FIREWALL("Firewall", "فایروال"),
    PORTS("Ports", "پورت‌ها"),
    NETWORK("Network", "شبکه"),
    USERS("Users & Keys", "کاربران و کلیدها"),
    CRON("Cron", "کران"),
    MYSQL("MySQL", "MySQL"),
    HEALTH("Health", "سلامت"),
    TOOLS("Disk & Grep", "دیسک و جست‌وجو")
}

private val SNIPPETS = listOf(
    "uptime",
    "df -h",
    "free -h",
    "top -bn1 | head -n 20",
    "ss -tulpn",
    "systemctl --failed",
    "journalctl -p err -n 40 --no-pager",
    "ls -la /var/www",
    "cat /etc/os-release"
)

@Composable
fun VpsScreen(
    serverId: Long,
    onBack: () -> Unit,
    viewModel: VpsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }
    val tabs = VpsTab.entries
    // Back from a sub-tab returns to the overview first, then closes the panel.
    val goBack: () -> Unit = {
        if (tab != 0) tab = 0 else onBack()
    }
    BackHandler(onBack = goBack)

    LaunchedEffect(serverId) { viewModel.init(serverId) }
    LaunchedEffect(tab) {
        if (tabs.getOrElse(tab) { VpsTab.OVERVIEW } == VpsTab.OVERVIEW) viewModel.startOverviewAutoRefresh()
        else viewModel.stopOverviewAutoRefresh()
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopOverviewAutoRefresh() }
    }
    LaunchedEffect(state.message) {
        val msg = state.message
        if (msg != null) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = goBack,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = tr("Back", "بازگشت"))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("Server panel", "پنل سرور"),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        state.server?.let { it.name.ifBlank { it.host } } ?: tr("SSH panel", "پنل SSH"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.busyLabel != null) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { index, item ->
                    val selected = index == tab
                    Surface(
                        onClick = { tab = index },
                        shape = RoundedCornerShape(50),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            tr(item.en, item.fa),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tabs.getOrElse(tab) { VpsTab.OVERVIEW }) {
                VpsTab.OVERVIEW -> OverviewTab(state, onRefresh = { viewModel.refreshOverview() })
                VpsTab.TERMINAL -> TerminalTab(state, viewModel)
                VpsTab.SERVICES -> ServicesTab(state, viewModel)
                VpsTab.PROCESSES -> ProcessesTab(state, viewModel)
                VpsTab.LOGS -> LogsTab(state, viewModel)
                VpsTab.FIREWALL -> FirewallTab(state, viewModel)
                VpsTab.PORTS -> PortsTab(state, viewModel)
                VpsTab.NETWORK -> NetworkTab(state, viewModel)
                VpsTab.USERS -> UsersTab(state, viewModel)
                VpsTab.CRON -> CronTab(state, viewModel)
                VpsTab.MYSQL -> MySqlTab(state, viewModel)
                VpsTab.HEALTH -> HealthTab(state, viewModel)
                VpsTab.TOOLS -> ToolsTab(state, viewModel)
            }
        }
    }
}

// ---------------- Overview ----------------

@Composable
private fun OverviewTab(state: VpsUiState, onRefresh: () -> Unit) {
    val o = state.overview
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        if (o == null) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        state.overviewError ?: tr("Reading server metrics...", "در حال خواندن آمار سرور..."),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            o.hostname.ifBlank { state.server?.host ?: "" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            listOf(o.osName, o.kernel).filter { it.isNotBlank() }.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = tr("Refresh", "به‌روزرسانی"), tint = Teal)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricBox(
                        tr("Uptime", "مدت روشن بودن"),
                        uptimeLabel(o.uptimeSeconds),
                        Modifier.weight(1f)
                    )
                    MetricBox(
                        tr("Load", "بار"),
                        String.format(java.util.Locale.US, "%.2f / %.2f / %.2f", o.load1, o.load5, o.load15),
                        Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SectionCard {
                SectionTitle(tr("CPU", "پردازنده"))
                Spacer(Modifier.height(8.dp))
                Text(
                    "${String.format(java.util.Locale.US, "%.1f", o.cpuPercent)}%  •  ${trNumber(o.cpuCores)} ${tr("cores", "هسته")}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                ProgressLine(o.cpuPercent.toFloat() / 100f)
            }
            Spacer(Modifier.height(10.dp))
            SectionCard {
                SectionTitle(tr("Memory", "حافظه"))
                Spacer(Modifier.height(8.dp))
                Text(
                    "${Format.size(o.memUsedKb * 1024)} / ${Format.size(o.memTotalKb * 1024)}  (${(o.memPercent * 100).toInt()}%)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                ProgressLine(o.memPercent)
                if (o.swapTotalKb > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${tr("Swap", "سوآپ")}: ${Format.size((o.swapTotalKb - o.swapFreeKb) * 1024)} / ${Format.size(o.swapTotalKb * 1024)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SectionCard {
                SectionTitle(tr("Disk", "دیسک"))
                Spacer(Modifier.height(8.dp))
                Text(
                    "${Format.size(o.diskUsedKb * 1024)} / ${Format.size(o.diskTotalKb * 1024)}  (${(o.diskPercent * 100).toInt()}%)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                ProgressLine(o.diskPercent)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${tr("Free", "باقی‌مانده")}: ${Format.size(o.diskFreeKb * 1024)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            SectionCard {
                SectionTitle(tr("Network", "شبکه"))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricBox(tr("Received", "دریافتی"), Format.size(o.rxBytes), Modifier.weight(1f))
                    MetricBox(tr("Sent", "ارسالی"), Format.size(o.txBytes), Modifier.weight(1f))
                }
            }
        }
        if (state.overviewError != null && o != null) {
            Spacer(Modifier.height(8.dp))
            Text(state.overviewError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MetricBox(title: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(3.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ProgressLine(fraction: Float) {
    val value = fraction.coerceIn(0f, 1f)
    val color = when {
        value >= 0.9f -> MaterialTheme.colorScheme.error
        value >= 0.7f -> Color(0xFFF59E0B)
        else -> Teal
    }
    LinearProgressIndicator(
        progress = { value },
        modifier = Modifier.fillMaxWidth().height(8.dp),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceVariant
    )
}

private fun uptimeLabel(seconds: Long): String {
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        days > 0 -> tr("${trNumber(days)}d ${trNumber(hours)}h", "${trNumber(days)} روز و ${trNumber(hours)} ساعت")
        hours > 0 -> tr("${trNumber(hours)}h ${trNumber(minutes)}m", "${trNumber(hours)} ساعت و ${trNumber(minutes)} دقیقه")
        else -> tr("${trNumber(minutes)}m", "${trNumber(minutes)} دقیقه")
    }
}

// ---------------- Terminal ----------------

@Composable
private fun TerminalTab(state: VpsUiState, vm: VpsViewModel) {
    var command by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    LaunchedEffect(state.terminal.size) {
        runCatching { scroll.animateScrollTo(scroll.maxValue) }
    }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SNIPPETS.forEach { snippet ->
                Surface(
                    onClick = { command = snippet },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Text(
                        snippet,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
        ) {
            if (state.terminal.isEmpty()) {
                Text(
                    tr("Run any shell command on the server. Output appears here.", "هر دستور شل را روی سرور اجرا کنید؛ خروجی اینجا نمایش داده می‌شود."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            state.terminal.forEach { entry ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        SelectionContainer {
                            Column {
                                Text(
                                    "❯ ${entry.command}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (entry.ok) Teal else MaterialTheme.colorScheme.error
                                )
                                if (entry.output.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        entry.output,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (state.terminalHistory.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.terminalHistory.reversed().take(12).forEach { history ->
                    Surface(
                        onClick = { command = history },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            history,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppTextField(
                value = command,
                onValueChange = { command = it },
                label = tr("Command", "دستور"),
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            GradientButton(
                text = tr("Run", "اجرا"),
                onClick = {
                    vm.runTerminal(command)
                    command = ""
                },
                enabled = command.isNotBlank() && state.busyLabel == null,
                height = 44,
                modifier = Modifier.width(96.dp)
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { vm.clearTerminal() }) {
                Text(tr("Clear output", "پاک کردن خروجی"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------- Services ----------------

@Composable
private fun ServicesTab(state: VpsUiState, vm: VpsViewModel) {
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var confirmAction by remember { mutableStateOf<Pair<String, String>?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SwitchRow(
            title = tr("Run privileged actions with sudo", "اجرای عملیات مدیریتی با sudo"),
            subtitle = tr("Uses sudo -n (passwordless sudo must be configured for the SSH user)", "از sudo -n استفاده می‌کند (کاربر SSH باید sudo بدون رمز داشته باشد)"),
            checked = useSudo,
            onCheckedChange = { useSudo = it }
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(tr("Reload services", "بارگذاری مجدد سرویس‌ها"), onClick = { vm.loadServices() }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Refresh, height = 42)
        }
        Spacer(Modifier.height(8.dp))
        if (state.services.isEmpty()) {
            Text(tr("No common web/database services were found. The list below shows all running units.", "سرویس وب/دیتابیس رایجی پیدا نشد. فهرست زیر همهٔ یونیت‌های در حال اجرا را نشان می‌دهد."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.services.forEach { service ->
            SectionCard(modifier = Modifier.padding(vertical = 5.dp), padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(
                                if (service.active) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                                RoundedCornerShape(50)
                            )
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(service.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(service.state, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    ActionChip(tr("Start", "روشن"), enabled = !service.active) { confirmAction = service.name to "start" }
                    ActionChip(tr("Stop", "خاموش"), enabled = service.active) { confirmAction = service.name to "stop" }
                    ActionChip(tr("Restart", "راه‌اندازی مجدد"), enabled = true) { confirmAction = service.name to "restart" }
                }
            }
        }
        if (state.runningServices.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            SectionCard(padding = 12) {
                SectionTitle(tr("Running services", "سرویس‌های در حال اجرا"))
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        state.runningServices.joinToString("\n") { "• $it" },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    val pending = confirmAction
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text(tr("Service action", "عملیات سرویس")) },
            text = { Text(tr("${pending.second} ${pending.first}?", "دستور ${pending.second} روی ${pending.first} اجرا شود؟")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.serviceAction(pending.first, pending.second, useSudo)
                    confirmAction = null
                }) { Text(tr("Run", "اجرا")) }
            },
            dismissButton = { TextButton(onClick = { confirmAction = null }) { Text(tr("Cancel", "انصراف")) } }
        )
    }
}

@Composable
private fun ActionChip(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.7f else 0.3f)
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

// ---------------- Processes ----------------

@Composable
private fun ProcessesTab(state: VpsUiState, vm: VpsViewModel) {
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var killTarget by remember { mutableStateOf<VpsProcess?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        item {
            SwitchRow(
                title = tr("Kill with sudo", "بستن با sudo"),
                checked = useSudo,
                onCheckedChange = { useSudo = it }
            )
            SoftButton(tr("Refresh processes", "به‌روزرسانی پروسه‌ها"), onClick = { vm.loadProcesses() }, icon = Icons.Rounded.Refresh, modifier = Modifier.fillMaxWidth(), height = 42)
            Spacer(Modifier.height(4.dp))
        }
        if (state.processes.isEmpty()) {
            item {
                Text(tr("Tap refresh to load running processes.", "برای دریافت پروسه‌های در حال اجرا روی به‌روزرسانی بزنید."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(state.processes, key = { it.pid }) { process ->
            SectionCard(padding = 10) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "#${process.pid}  ${process.command}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${process.user} • ${String.format(java.util.Locale.US, "%.1f", process.cpu)}% CPU • ${String.format(java.util.Locale.US, "%.1f", process.memory)}% RAM • ${Format.size(process.rssKb * 1024)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { killTarget = process }) {
                        Icon(Icons.Rounded.Close, contentDescription = tr("Kill process", "بستن پروسه"), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    val target = killTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { killTarget = null },
            title = { Text(tr("Stop process", "بستن پروسه")) },
            text = { Text(tr("Force-stop PID ${target.pid} (${target.command})?", "پروسه ${target.pid} (${target.command}) به‌اجبار بسته شود؟")) },
            confirmButton = {
                TextButton(onClick = {
                    vm.killProcess(target.pid, useSudo)
                    killTarget = null
                }) { Text(tr("Kill", "بستن"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { killTarget = null }) { Text(tr("Cancel", "انصراف")) } }
        )
    }
}

// ---------------- Logs ----------------

@Composable
private fun LogsTab(state: VpsUiState, vm: VpsViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SoftButton(tr("Load log sources", "بارگذاری منابع لاگ"), onClick = { vm.loadLogs() }, icon = Icons.Rounded.Refresh, modifier = Modifier.fillMaxWidth(), height = 42)
        Spacer(Modifier.height(8.dp))
        if (state.runningServices.isNotEmpty()) {
            SectionTitle(tr("Service logs (journal)", "لاگ سرویس‌ها (ژورنال)"))
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.runningServices.take(30).forEach { unit ->
                    ActionChip(unit) { vm.openJournal(unit) }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (state.logFiles.isNotEmpty()) {
            SectionTitle(tr("Log files", "فایل‌های لاگ"))
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.logFiles.forEach { file ->
                    Surface(
                        onClick = { vm.openLogFile(file.name) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(file.name, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                            Text(Format.size(file.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (state.logText.isNotBlank()) {
            SectionCard(padding = 12) {
                SectionTitle(state.logTitle.ifBlank { tr("Output", "خروجی") })
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        state.logText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }
        } else if (state.logFiles.isEmpty() && state.runningServices.isEmpty()) {
            Text(
                tr("Tap “Load log sources” to list service journals and /var/log files.", "برای دیدن ژورنال سرویس‌ها و فایل‌های /var/log روی «بارگذاری منابع لاگ» بزنید."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- Firewall ----------------

@Composable
private fun FirewallTab(state: VpsUiState, vm: VpsViewModel) {
    var port by rememberSaveable { mutableStateOf("") }
    var ip by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SoftButton(tr("Load firewall rules", "بارگذاری قوانین فایروال"), onClick = { vm.loadFirewall() }, icon = Icons.Rounded.Refresh, modifier = Modifier.fillMaxWidth(), height = 42)
        Spacer(Modifier.height(8.dp))
        SectionTitle(tr("Open a port (UFW)", "باز کردن پورت (UFW)"))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppTextField(
                value = port,
                onValueChange = { value -> port = value.filter { it.isDigit() }.take(5) },
                label = tr("Port", "پورت"),
                modifier = Modifier.weight(1f),
                keyboardType = KeyboardType.Number
            )
            Spacer(Modifier.width(8.dp))
            SoftButton(tr("Allow", "باز کن"), onClick = {
                if (port.isNotBlank()) vm.runFirewall("sudo -n ufw allow ${port}/tcp && sudo -n ufw reload", tr("Allowing port...", "در حال باز کردن پورت..."))
            }, enabled = port.isNotBlank(), height = 42)
            Spacer(Modifier.width(6.dp))
            SoftButton(tr("Deny", "ببند"), onClick = {
                if (port.isNotBlank()) vm.runFirewall("sudo -n ufw delete allow ${port}/tcp && sudo -n ufw reload", tr("Closing port...", "در حال بستن پورت..."))
            }, enabled = port.isNotBlank(), height = 42)
        }
        Spacer(Modifier.height(10.dp))
        SectionTitle(tr("Unban IP from fail2ban (sshd)", "رفع مسدودی IP از fail2ban (sshd)"))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppTextField(
                value = ip,
                onValueChange = { ip = it.trim().take(45) },
                label = tr("IP address", "آدرس IP"),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            SoftButton(tr("Unban", "رفع مسدودی"), onClick = {
                val safeIp = ip.filter { it.isDigit() || it == '.' || it == ':' }
                if (safeIp.isNotBlank()) vm.runFirewall("sudo -n fail2ban-client set sshd unbanip $safeIp 2>&1", tr("Unbanning IP...", "در حال رفع مسدودی..."))
            }, enabled = ip.isNotBlank(), height = 42)
        }
        Spacer(Modifier.height(10.dp))
        SectionCard(padding = 12) {
            SectionTitle(tr("Current rules", "قوانین فعلی"))
            Spacer(Modifier.height(6.dp))
            SelectionContainer {
                Text(
                    state.firewallText.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- Users & keys ----------------

@Composable
private fun PortsTab(state: VpsUiState, vm: VpsViewModel) {
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { if (!state.portsLoaded) vm.loadPorts() }
    val filtered = remember(state.ports, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) state.ports else state.ports.filter {
            it.port.contains(q) || it.process.lowercase().contains(q) || it.protocol.contains(q)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTextField(
                value = query,
                onValueChange = { query = it.take(40) },
                label = tr("Filter by port or process", "فیلتر بر اساس پورت یا برنامه"),
                modifier = Modifier.weight(1f)
            )
            SoftButton(
                tr("Refresh", "به‌روزرسانی"),
                onClick = { vm.loadPorts() },
                icon = Icons.Rounded.Refresh,
                height = 42
            )
        }
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            SectionCard(padding = 14) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!state.portsLoaded) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        if (state.portsLoaded) tr("No listening ports reported by the server", "سرور پورت در حال گوش‌دادنی گزارش نکرد")
                        else tr("Reading listening ports...", "در حال خواندن پورت‌های باز..."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            SectionTitle(tr("${filtered.size} listening sockets", "${trNumber(filtered.size)} سوکت در حال گوش‌دادن"))
            Spacer(Modifier.height(6.dp))
            filtered.forEach { p ->
                SectionCard(padding = 12, modifier = Modifier.padding(bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (p.protocol == "tcp") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                p.protocol.uppercase(),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (p.protocol == "tcp") MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                ":${p.port}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                p.address,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (p.process.isNotBlank()) {
                            Text(
                                p.process,
                                style = MaterialTheme.typography.labelMedium,
                                color = Teal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun NetworkTab(state: VpsUiState, vm: VpsViewModel) {
    LaunchedEffect(Unit) { if (!state.netLoaded) vm.loadNetwork() }
    val totalRx = remember(state.netIfaces) { state.netIfaces.filter { it.name != "lo" }.sumOf { it.rxBytes } }
    val totalTx = remember(state.netIfaces) { state.netIfaces.filter { it.name != "lo" }.sumOf { it.txBytes } }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SoftButton(
            tr("Measure network traffic", "اندازه‌گیری ترافیک شبکه"),
            onClick = { vm.loadNetwork() },
            icon = Icons.Rounded.Speed,
            modifier = Modifier.fillMaxWidth(),
            height = 42
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricBox(tr("Download", "دریافت"), Format.speed(state.netRxBps), Modifier.weight(1f))
            MetricBox(tr("Upload", "ارسال"), Format.speed(state.netTxBps), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricBox(tr("Total received", "مجموع دریافت"), Format.size(totalRx), Modifier.weight(1f))
            MetricBox(tr("Total sent", "مجموع ارسال"), Format.size(totalTx), Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        SectionTitle(tr("Interfaces", "اینترفیس‌ها"))
        Spacer(Modifier.height(6.dp))
        if (state.netIfaces.isEmpty()) {
            SectionCard(padding = 14) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!state.netLoaded) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        if (state.netLoaded) tr("No interface data reported", "اطلاعاتی از اینترفیس‌ها گزارش نشد")
                        else tr("Reading network counters...", "در حال خواندن شمارنده‌های شبکه..."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            state.netIfaces.forEach { iface ->
                SectionCard(padding = 12, modifier = Modifier.padding(bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            iface.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            tr("RX ${Format.size(iface.rxBytes)} • TX ${Format.size(iface.txBytes)}", "دریافت ${Format.size(iface.rxBytes)} • ارسال ${Format.size(iface.txBytes)}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun UsersTab(state: VpsUiState, vm: VpsViewModel) {
    var useSudo by rememberSaveable { mutableStateOf(false) }
    var newKey by rememberSaveable { mutableStateOf("") }
    var home by rememberSaveable { mutableStateOf("~") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SoftButton(tr("Load users", "بارگذاری کاربران"), onClick = { vm.loadUsers() }, icon = Icons.Rounded.Refresh, modifier = Modifier.fillMaxWidth(), height = 42)
        Spacer(Modifier.height(8.dp))
        if (state.users.isNotEmpty()) {
            SectionTitle(tr("Users", "کاربران"))
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.users.forEach { user ->
                    Surface(
                        onClick = {
                            home = user.home
                            vm.loadKeys(user.home, useSudo)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text("${user.home} • ${user.shell}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(tr("Keys", "کلیدها"), style = MaterialTheme.typography.labelSmall, color = Teal)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        SectionTitle(tr("Authorized SSH keys", "کلیدهای مجاز SSH"))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppTextField(
                value = home,
                onValueChange = { home = it.trim() },
                label = tr("User home folder", "پوشه خانه کاربر"),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            SoftButton(tr("Load", "بارگذاری"), onClick = { vm.loadKeys(home.ifBlank { "~" }, useSudo) }, height = 42)
        }
        Spacer(Modifier.height(6.dp))
        SwitchRow(
            title = tr("Use sudo for keys", "استفاده از sudo برای کلیدها"),
            checked = useSudo,
            onCheckedChange = { useSudo = it }
        )
        if (state.keys.isEmpty()) {
            Text(tr("No authorized keys found for this user.", "کلید مجازی برای این کاربر پیدا نشد."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.keys.forEachIndexed { index, key ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "#${index + 1}  ${key.take(60)}${if (key.length > 60) "…" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = { vm.removeKey(state.keysHome.ifBlank { home }, key, useSudo) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Remove key", "حذف کلید"), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        AppTextField(
            value = newKey,
            onValueChange = { newKey = it },
            label = tr("New public key (ssh-ed25519 / ssh-rsa ...)", "کلید عمومی جدید (ssh-ed25519 / ssh-rsa ...)"),
            singleLine = false,
            minLines = 3
        )
        Spacer(Modifier.height(6.dp))
        GradientButton(
            text = tr("Add key", "افزودن کلید"),
            onClick = {
                vm.addKey(home.ifBlank { "~" }, newKey, useSudo)
                newKey = ""
            },
            enabled = newKey.isNotBlank(),
            icon = Icons.Rounded.Add,
            height = 44,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- Cron ----------------

@Composable
private fun CronTab(state: VpsUiState, vm: VpsViewModel) {
    var useSudo by rememberSaveable { mutableStateOf(false) }
    var line by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SoftButton(tr("Load cron jobs", "بارگذاری کارهای کران"), onClick = { vm.loadCron() }, icon = Icons.Rounded.Refresh, modifier = Modifier.fillMaxWidth(), height = 42)
        Spacer(Modifier.height(6.dp))
        SwitchRow(
            title = tr("Use sudo (root crontab)", "استفاده از sudo (کران روت)"),
            checked = useSudo,
            onCheckedChange = { useSudo = it }
        )
        if (state.cron.isEmpty()) {
            Text(tr("No cron jobs found for this user.", "کار کرانی برای این کاربر پیدا نشد."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.cron.forEach { job ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(job, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.deleteCron(job, useSudo) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        AppTextField(
            value = line,
            onValueChange = { line = it },
            label = tr("New cron line, e.g. 0 3 * * * /root/backup.sh", "خط کران جدید، مثلاً 0 3 * * * /root/backup.sh"),
            singleLine = false,
            minLines = 2
        )
        Spacer(Modifier.height(6.dp))
        GradientButton(
            text = tr("Add cron job", "افزودن کار کران"),
            onClick = {
                vm.addCron(line, useSudo)
                line = ""
            },
            enabled = line.isNotBlank() && line.trim().split(Regex("\\s+")).size >= 6,
            icon = Icons.Rounded.Add,
            height = 44,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- MySQL ----------------

@Composable
private fun MySqlTab(state: VpsUiState, vm: VpsViewModel) {
    var user by rememberSaveable { mutableStateOf("root") }
    var password by rememberSaveable { mutableStateOf("") }
    var database by rememberSaveable { mutableStateOf("") }
    var sql by rememberSaveable { mutableStateOf("SHOW DATABASES") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Text(
            tr("Runs MySQL/MariaDB queries over the SSH connection. Credentials are not saved.", "کوئری‌های MySQL/MariaDB را از طریق اتصال SSH اجرا می‌کند. اطلاعات ورود ذخیره نمی‌شود."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTextField(value = user, onValueChange = { user = it }, label = tr("Username", "نام کاربری"), modifier = Modifier.weight(1f))
            AppTextField(
                value = password,
                onValueChange = { password = it },
                label = tr("Password", "رمز عبور"),
                modifier = Modifier.weight(1f),
                isPassword = true,
                passwordVisible = showPassword,
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Rounded.Search else Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
        }
        Spacer(Modifier.height(8.dp))
        AppTextField(value = database, onValueChange = { database = it }, label = tr("Database (optional)", "دیتابیس (اختیاری)"))
        Spacer(Modifier.height(8.dp))
        AppTextField(
            value = sql,
            onValueChange = { sql = it },
            label = tr("SQL query", "کوئری SQL"),
            singleLine = false,
            minLines = 3
        )
        Spacer(Modifier.height(8.dp))
        GradientButton(
            text = tr("Run query", "اجرای کوئری"),
            onClick = { vm.runSql(user, password, database, sql) },
            enabled = sql.isNotBlank() && user.isNotBlank() && state.busyLabel == null,
            icon = Icons.Rounded.PlayArrow,
            height = 44,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        SectionCard(padding = 12) {
            SectionTitle(tr("Result", "نتیجه"))
            Spacer(Modifier.height(6.dp))
            SelectionContainer {
                Text(
                    state.sqlResult.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- Health ----------------

@Composable
private fun HealthTab(state: VpsUiState, vm: VpsViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SoftButton(tr("Check server health", "بررسی سلامت سرور"), onClick = { vm.loadHealth() }, icon = Icons.Rounded.Refresh, modifier = Modifier.fillMaxWidth(), height = 42)
        Spacer(Modifier.height(8.dp))
        val health = state.health
        if (health == null) {
            Text(
                tr("Checks installed software versions, memory, disk, open ports and pending updates.", "نسخهٔ نرم‌افزارها، حافظه، دیسک، پورت‌های باز و آپدیت‌های در دسترس را بررسی می‌کند."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricBox(tr("Pending updates", "آپدیت‌های در دسترس"), trNumber(health.pendingUpdates), Modifier.weight(1f))
                MetricBox(tr("Listening sockets", "سوکت‌های گوش‌دهنده"), trNumber(health.openPorts), Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            health.sections.forEach { section ->
                SectionCard(modifier = Modifier.padding(vertical = 4.dp), padding = 12) {
                    SectionTitle(section.title)
                    Spacer(Modifier.height(4.dp))
                    SelectionContainer {
                        Text(
                            section.body,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------- Tools: disk & grep ----------------

@Composable
private fun ToolsTab(state: VpsUiState, vm: VpsViewModel) {
    var path by rememberSaveable { mutableStateOf("/var/www") }
    var pattern by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        SectionTitle(tr("Disk usage analyzer", "تحلیل مصرف دیسک"))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppTextField(value = path, onValueChange = { path = it }, label = tr("Path", "مسیر"), modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SoftButton(tr("Analyze", "تحلیل"), onClick = { vm.analyzeDisk(path) }, icon = Icons.Rounded.Storage, height = 42)
        }
        if (state.diskEntries.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            SectionCard(padding = 12) {
                SectionTitle(tr("Largest folders", "بزرگ‌ترین پوشه‌ها"))
                Spacer(Modifier.height(4.dp))
                state.diskEntries.forEach { entry ->
                    DiskRow(entry)
                }
            }
        }
        if (state.largeFiles.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            SectionCard(padding = 12) {
                SectionTitle(tr("Large files (+50 MB)", "فایل‌های بزرگ (بیش از ۵۰ مگابایت)"))
                Spacer(Modifier.height(4.dp))
                state.largeFiles.forEach { entry ->
                    DiskRow(entry)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        SectionTitle(tr("Search inside server files", "جست‌وجو در محتوای فایل‌های سرور"))
        Spacer(Modifier.height(6.dp))
        AppTextField(value = pattern, onValueChange = { pattern = it }, label = tr("Text to search", "متن مورد جست‌وجو"))
        Spacer(Modifier.height(6.dp))
        GradientButton(
            text = tr("Search contents", "جست‌وجوی محتوا"),
            onClick = { vm.grepContent(pattern, path) },
            enabled = pattern.isNotBlank() && state.busyLabel == null,
            icon = Icons.Rounded.Search,
            height = 44,
            modifier = Modifier.fillMaxWidth()
        )
        if (state.grepResult.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            SectionCard(padding = 12) {
                SectionTitle(tr("Matches for", "نتایج برای") + " “${state.grepQuery}”")
                Spacer(Modifier.height(4.dp))
                SelectionContainer {
                    Text(
                        state.grepResult,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DiskRow(entry: DiskEntry) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            entry.path,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(8.dp))
        Text(Format.size(entry.sizeKb * 1024), style = MaterialTheme.typography.labelSmall, color = Teal, fontWeight = FontWeight.Bold)
    }
}
