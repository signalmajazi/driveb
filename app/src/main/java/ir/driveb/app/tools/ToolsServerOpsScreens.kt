package ir.driveb.app.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.util.Format
import ir.driveb.app.vps.DownloadManagers
import ir.driveb.app.vps.ServerDownload
import ir.driveb.app.vps.DockerContainer
import ir.driveb.app.vps.DockerImage
import ir.driveb.app.vps.DockerStat
import ir.driveb.app.vps.CertInfo
import ir.driveb.app.vps.VnstatSummary
import ir.driveb.app.vps.TrafficSnapshot
import ir.driveb.app.vps.DiskMount
import ir.driveb.app.vps.ServerOpsCommands
import ir.driveb.app.vps.SshManager
import ir.driveb.app.vps.SshResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class OpsPage {
    HOME, DOWNLOADS, SCHED_DL, DOCKER, APPS, CERTS, TRAFFIC, DISK, BATCH, SNIPPETS, TRANSFER
}

@Composable
fun ServerOpsScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(OpsPage.HOME) }
    BackHandler(enabled = page != OpsPage.HOME) { page = OpsPage.HOME }
    when (page) {
        OpsPage.HOME -> OpsHome(onBack = onBack, onOpen = { page = it })
        OpsPage.DOWNLOADS -> DownloadsScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.SCHED_DL -> ScheduledDownloadsScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.DOCKER -> DockerScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.APPS -> AppInstallerScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.CERTS -> CertsScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.TRAFFIC -> TrafficScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.DISK -> DiskScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.BATCH -> BatchScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.SNIPPETS -> SnippetsScreen(servers, onBack = { page = OpsPage.HOME })
        OpsPage.TRANSFER -> TransferSyncScreen(servers, onBack = { page = OpsPage.HOME })
    }
}

private fun sshOnly(servers: List<ServerConfig>): List<ServerConfig> =
    servers.filter { it.protocol == ProtocolType.SFTP }

@Composable
private fun OpsCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TintedIconBox(icon = icon)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
            Icon(Icons.Rounded.ChevronLeft, contentDescription = null)
        }
    }
}

@Composable
private fun OpsHome(onBack: () -> Unit, onOpen: (OpsPage) -> Unit) {
    ToolsPage(
        title = tr("Server operations", "عملیات سرور"),
        subtitle = tr("Downloads, Docker, one-click apps, SSL, traffic and disk tools", "دانلود، داکر، نصب یک‌کلیکی، SSL، ترافیک و مدیریت دیسک"),
        onBack = onBack
    ) {
        OpsCard(Icons.Rounded.Download, tr("Server download manager", "مدیر دانلود سرور"), tr("aria2, qBittorrent, Transmission and yt-dlp", "aria2، qBittorrent، Transmission و yt-dlp")) { onOpen(OpsPage.DOWNLOADS) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Schedule, tr("Scheduled downloads", "دانلود زمان‌بندی‌شده"), tr("Start a download every day at a set hour", "شروع خودکار دانلود در ساعت مشخص هر روز")) { onOpen(OpsPage.SCHED_DL) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Terminal, tr("Docker manager", "مدیر داکر"), tr("Containers, images, stats and cleanup", "کانتینرها، ایمیج‌ها، مصرف منابع و پاک‌سازی")) { onOpen(OpsPage.DOCKER) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Extension, tr("One-click app installer", "نصب یک‌کلیکی برنامه"), tr("WordPress, n8n, Nextcloud, Gitea, Vaultwarden, WireGuard", "وردپرس، n8n، نکست‌کلود، گیت‌آ، Vaultwarden، WireGuard")) { onOpen(OpsPage.APPS) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Lock, tr("Let's Encrypt certificates", "گواهی Let's Encrypt"), tr("Issue free SSL, including wildcard via DNS", "گرفتن SSL رایگان، شامل وایلدکارد با DNS")) { onOpen(OpsPage.CERTS) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Speed, tr("Traffic & connections", "ترافیک و اتصال‌ها"), tr("Live speed, vnStat bandwidth and open ports", "سرعت لحظه‌ای، آمار vnStat و پورت‌های باز")) { onOpen(OpsPage.TRAFFIC) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Storage, tr("Disks & cleanup", "دیسک و پاک‌سازی"), tr("Disk usage, big folders and safe cleanup", "مصرف دیسک، پوشه‌های بزرگ و پاک‌سازی امن")) { onOpen(OpsPage.DISK) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Cloud, tr("Rsync & rclone sync", "همگام‌سازی rsync و rclone"), tr("Sync folders to S3, Backblaze or Google Drive", "همگام‌سازی پوشه با S3، Backblaze یا گوگل‌درایو")) { onOpen(OpsPage.TRANSFER) }
        ToolGap(10)
        OpsCard(Icons.Rounded.Sync, tr("Batch operations", "عملیات گروهی"), tr("Run one action on several servers at once", "اجرای یک دستور روی چند سرور به‌صورت هم‌زمان")) { onOpen(OpsPage.BATCH) }
        ToolGap(10)
        OpsCard(Icons.Rounded.WifiTethering, tr("Command snippets", "دستورهای ذخیره‌شده"), tr("Save reusable server commands and run them fast", "ذخیره دستورهای پرکاربرد و اجرای سریع آن‌ها")) { onOpen(OpsPage.SNIPPETS) }
    }
}

@Composable
internal fun ResultBlock(text: String?) {
    if (text.isNullOrBlank()) return
    ToolGap(8)
    SectionCard(padding = 12) { OutputBlock(text) }
}

@Composable
private fun ManagerChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
        )
    )
}

@Composable
private fun PickerRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, title) ->
            ManagerChip(title, selected == value, true) { onSelect(value) }
        }
    }
}

// ---------- Download manager ----------

@Composable
fun DownloadsScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var managers by remember { mutableStateOf<DownloadManagers?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var manager by remember { mutableStateOf("aria2") }
    var items by remember { mutableStateOf<List<ServerDownload>>(emptyList()) }
    var listLoaded by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf("") }
    var dir by remember { mutableStateOf("") }
    var filename by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(ToolSettings.downloadManagerSettings(context)) }

    val server = sshServers.firstOrNull { it.id == selectedServer }
    val cfg = settings.firstOrNull { it.serverId == selectedServer }

    fun saveCfg(next: DownloadManagerSettings) {
        val list = ToolSettings.downloadManagerSettings(context).filter { it.serverId != next.serverId } + next
        ToolSettings.saveDownloadManagerSettings(context, list)
        settings = ToolSettings.downloadManagerSettings(context)
    }

    fun secretOf(enc: String): String = if (enc.isBlank()) "" else runCatching { ToolSettings.decryptSecret(enc) }.getOrDefault("")

    fun detect() {
        val s = server ?: return
        if (busy) return
        busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.DETECT, 30_000) }.getOrNull() }
            if (res != null && res.text.isNotBlank()) {
                val m = ServerOpsCommands.parseManagers(res.text)
                managers = m
                if (m.aria2) manager = "aria2" else if (m.qbit) manager = "qbit" else if (m.transmission) manager = "transmission"
                if (dir.isBlank()) dir = cfg?.defaultDir ?: "/root/downloads"
                if (!m.any) result = tr("No download manager found on this server. Install aria2, qBittorrent or Transmission first.", "هیچ مدیر دانلودی روی این سرور پیدا نشد. ابتدا aria2، qBittorrent یا Transmission نصب کنید.")
                else result = null
            } else {
                result = tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
            }
            busy = false
        }
    }

    fun refresh() {
        val s = server ?: return
        if (busy) return
        val m = managers ?: return
        busy = true
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                runCatching {
                    val cmd = when (manager) {
                        "qbit" -> {
                            val c = cfg ?: DownloadManagerSettings(s.id)
                            ServerOpsCommands.qbitList(c.qbitPort, c.qbitScheme, c.qbitUser, secretOf(c.qbitPassEnc))
                        }
                        "transmission" -> {
                            val c = cfg ?: DownloadManagerSettings(s.id)
                            ServerOpsCommands.transmissionList(c.transUser, secretOf(c.transPassEnc))
                        }
                        else -> ServerOpsCommands.aria2List(secretOf(cfg?.aria2SecretEnc.orEmpty()))
                    }
                    val r = SshManager.exec(s, cmd, 35_000)
                    when (manager) {
                        "qbit" -> ServerOpsCommands.parseQbit(r.text)
                        "transmission" -> ServerOpsCommands.parseTransmission(r.text)
                        else -> ServerOpsCommands.parseAria2(r.text)
                    }
                }.getOrElse {
                    result = it.message ?: tr("Failed to load the list", "دریافت لیست ناموفق بود")
                    emptyList()
                }
            }
            items = out
            listLoaded = true
            if (out.isEmpty() && result == null) result = tr("The queue is empty.", "صف دانلود خالی است.")
            busy = false
        }
    }

    fun add() {
        val s = server ?: return
        val link = url.trim()
        if (link.isBlank()) return
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    val cmd = when (manager) {
                        "qbit" -> {
                            val c = cfg ?: DownloadManagerSettings(s.id)
                            ServerOpsCommands.qbitAdd(link, dir.ifBlank { c.defaultDir }, c.qbitPort, c.qbitScheme, c.qbitUser, secretOf(c.qbitPassEnc))
                        }
                        "transmission" -> {
                            val c = cfg ?: DownloadManagerSettings(s.id)
                            ServerOpsCommands.transmissionAdd(link, dir.ifBlank { c.defaultDir }, c.transUser, secretOf(c.transPassEnc))
                        }
                        else -> ServerOpsCommands.aria2Add(link, dir, secretOf(cfg?.aria2SecretEnc.orEmpty()), filename.trim())
                    }
                    val r = SshManager.exec(s, cmd, 35_000)
                    if (r.text.isNotBlank()) r.text.take(600) else tr("Sent", "ارسال شد")
                }.getOrElse { it.message ?: tr("Failed", "ناموفق بود") }
            }
            result = text
            url = ""
            filename = ""
            busy = false
            refresh()
        }
    }

    fun action(item: ServerDownload, act: String) {
        val s = server ?: return
        if (busy) return
        busy = true
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val cmd = when (item.manager) {
                        "qbit" -> {
                            val c = cfg ?: DownloadManagerSettings(s.id)
                            ServerOpsCommands.qbitAction(act, item.id, c.qbitPort, c.qbitScheme, c.qbitUser, secretOf(c.qbitPassEnc))
                        }
                        "transmission" -> {
                            val c = cfg ?: DownloadManagerSettings(s.id)
                            ServerOpsCommands.transmissionAction(act, item.id, c.transUser, secretOf(c.transPassEnc))
                        }
                        else -> {
                            val mapped = if (act == "delete") "remove" else act
                            ServerOpsCommands.aria2Action(mapped, item.id, secretOf(cfg?.aria2SecretEnc.orEmpty()))
                        }
                    }
                    SshManager.exec(s, cmd, 25_000)
                }.onFailure { result = it.message }
            }
            busy = false
            refresh()
        }
    }

    LaunchedEffect(selectedServer) {
        managers = null
        items = emptyList()
        listLoaded = false
        result = null
        if (dir.isBlank()) dir = cfg?.defaultDir ?: "/root/downloads"
        detect()
    }

    ToolsPage(
        title = tr("Server download manager", "مدیر دانلود سرور"),
        subtitle = tr("Queue downloads on the server with aria2, qBittorrent, Transmission or yt-dlp", "صف دانلود روی سرور با aria2، qBittorrent، Transmission یا yt-dlp"),
        onBack = onBack
    ) {
        ServerChips(servers = sshOnly(servers), selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(10)
        if (sshServers.isEmpty()) {
            EmptyState(tr("No SFTP server", "سرور SFTP ندارید"), tr("Add an SFTP server to use server tools.", "برای استفاده از ابزارهای سرور یک سرور SFTP اضافه کنید."))
            return@ToolsPage
        }
        val m = managers
        if (m != null) {
            SectionCard {
                ToolLine(tr("aria2", "aria2"), if (m.aria2) (if (m.aria2Running) tr("installed • running", "نصب • در حال اجرا") else tr("installed • stopped", "نصب • متوقف")) else tr("not installed", "نصب نیست"))
                ToolLine("qBittorrent", if (m.qbit) (if (m.qbitRunning) tr("installed • running", "نصب • در حال اجرا") else tr("installed • stopped", "نصب • متوقف")) else tr("not installed", "نصب نیست"))
                ToolLine("Transmission", if (m.transmission) (if (m.transmissionRunning) tr("installed • running", "نصب • در حال اجرا") else tr("installed • stopped", "نصب • متوقف")) else tr("not installed", "نصب نیست"))
                ToolLine("yt-dlp", if (m.ytdlp) tr("installed", "نصب") else tr("not installed", "نصب نیست"))
                ToolLine(tr("Free space", "فضای آزاد"), Format.size(m.freeKb * 1024L))
            }
            ToolGap(10)
        }
        PickerRow(
            label = tr("Download manager", "مدیر دانلود"),
            options = buildList {
                add("aria2" to "aria2")
                add("qbit" to "qBittorrent")
                add("transmission" to "Transmission")
                add("ytdlp" to "yt-dlp")
            },
            selected = manager,
            onSelect = { manager = it; items = emptyList(); listLoaded = false; result = null }
        )
        ToolGap(4)
        SectionCard {
            AppTextField(url, { url = it }, tr("Link / magnet / video URL", "لینک، مگنت یا آدرس ویدیو"))
            ToolGap(8)
            AppTextField(dir, { dir = it }, tr("Save folder on server", "پوشه ذخیره روی سرور"))
            if (manager == "aria2") {
                ToolGap(8)
                AppTextField(filename, { filename = it }, tr("File name (optional)", "نام فایل (اختیاری)"))
            }
            ToolGap(10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton(
                    text = if (busy) tr("Working…", "در حال انجام…") else tr("Download", "دانلود"),
                    onClick = { add() },
                    enabled = !busy && url.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    height = 46
                )
                SoftButton(
                    text = tr("Refresh", "به‌روزرسانی"),
                    onClick = { refresh() },
                    enabled = !busy && manager != "ytdlp",
                    modifier = Modifier.weight(1f),
                    height = 46,
                    icon = Icons.Rounded.Refresh
                )
            }
            ToolGap(8)
            if (manager == "ytdlp") {
                SoftButton(
                    text = tr("Download with yt-dlp", "دانلود با yt-dlp"),
                    onClick = {
                        val s = server ?: return@SoftButton
                        if (busy || url.isBlank()) return@SoftButton
                        busy = true
                        scope.launch {
                            val text = withContext(Dispatchers.IO) {
                                runCatching {
                                    val cmd = ServerOpsCommands.ytdlpBackground(url.trim(), dir.ifBlank { "/root/downloads" }, "best", true, "main")
                                    SshManager.exec(s, cmd, 30_000).text.take(600)
                                }.getOrElse { it.message ?: "" }
                            }
                            result = text
                            busy = false
                        }
                    },
                    enabled = !busy && url.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    height = 46,
                    icon = Icons.Rounded.Download
                )
            }
        }
        ToolGap(10)
        if (manager == "ytdlp" && result != null) {
            SectionCard(padding = 12) { OutputBlock(result.orEmpty()) }
        } else if (items.isNotEmpty()) {
            SectionCard {
                Text(
                    tr("Queue", "صف دانلود"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                ToolGap(6)
                items.forEach { item ->
                    DownloadRow(item) { act ->
                        action(item, act)
                    }
                    if (item != items.last()) ToolGap(8)
                }
            }
        } else if (listLoaded) {
            EmptyState(
                tr("Queue is empty", "صف خالی است"),
                tr("Add a link above to start a download.", "برای شروع دانلود یک لینک بالا وارد کنید."),
                icon = Icons.Rounded.Download
            )
        }
        ResultBlock(result)
    }
}

@Composable
private fun DownloadRow(item: ServerDownload, onAction: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.name.ifBlank { item.id }, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                Text(
                    "${statusLabel(item.status)} • ${Format.size(item.doneBytes)} / ${Format.size(item.totalBytes)}" +
                        if (item.speedBps > 0) " • ${Format.speed(item.speedBps)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (item.status == "active") {
                IconButton(onClick = { onAction("pause") }) { Icon(Icons.Rounded.Pause, contentDescription = tr("Pause", "توقف")) }
            } else if (item.status == "paused" || item.status == "waiting") {
                IconButton(onClick = { onAction("unpause") }) { Icon(Icons.Rounded.PlayArrow, contentDescription = tr("Resume", "ادامه")) }
            }
            if (item.status == "done" && item.manager == "aria2") {
                IconButton(onClick = { onAction("removeResult") }) { Icon(Icons.Rounded.Delete, contentDescription = tr("Remove", "حذف")) }
            } else if (item.status != "done") {
                IconButton(onClick = { onAction("delete") }) { Icon(Icons.Rounded.Delete, contentDescription = tr("Remove", "حذف")) }
            }
        }
        if (item.totalBytes > 0 && item.status == "active") {
            LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun statusLabel(status: String): String = when (status) {
    "active" -> tr("Downloading", "در حال دانلود")
    "waiting" -> tr("Queued", "در صف")
    "paused" -> tr("Paused", "متوقف")
    "done" -> tr("Done", "تمام شد")
    "error" -> tr("Error", "خطا")
    else -> status
}

// ---------- Scheduled downloads ----------

@Composable
fun ScheduledDownloadsScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var url by remember { mutableStateOf("") }
    var dir by remember { mutableStateOf("") }
    var filename by remember { mutableStateOf("") }
    var manager by remember { mutableStateOf("aria2") }
    var hour by remember { mutableStateOf("2") }
    var list by remember { mutableStateOf(ToolSettings.scheduledDownloads(context)) }

    fun save(next: List<ScheduledDownload>) {
        ToolSettings.saveScheduledDownloads(context, next)
        list = ToolSettings.scheduledDownloads(context)
    }

    ToolsPage(
        title = tr("Scheduled downloads", "دانلود زمان‌بندی‌شده"),
        subtitle = tr("Every day at the chosen hour the server starts the download automatically", "هر روز در ساعت انتخابی، سرور دانلود را خودکار شروع می‌کند"),
        onBack = onBack
    ) {
        ServerChips(servers = sshOnly(servers), selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(10)
        SectionCard {
            AppTextField(url, { url = it }, tr("Link / magnet / video URL", "لینک، مگنت یا آدرس ویدیو"))
            ToolGap(8)
            AppTextField(dir, { dir = it }, tr("Save folder (leave empty for default)", "پوشه ذخیره (خالی = پیش‌فرض)"))
            ToolGap(8)
            PickerRow(
                label = tr("Download manager", "مدیر دانلود"),
                options = listOf("aria2" to "aria2", "qbit" to "qBittorrent", "transmission" to "Transmission", "ytdlp" to "yt-dlp"),
                selected = manager,
                onSelect = { manager = it }
            )
            if (manager == "aria2") {
                AppTextField(filename, { filename = it }, tr("File name (optional)", "نام فایل (اختیاری)"))
                ToolGap(8)
            }
            AppTextField(hour, { hour = it.filter { ch -> ch.isDigit() }.take(2) }, tr("Hour of day (0–23)", "ساعت روز (۰ تا ۲۳)"))
            ToolGap(10)
            GradientButton(
                text = tr("Save schedule", "ذخیره زمان‌بندی"),
                onClick = {
                    val h = hour.toIntOrNull()?.coerceIn(0, 23) ?: 2
                    val item = ScheduledDownload(
                        id = UUID.randomUUID().toString(),
                        serverId = selectedServer,
                        url = url.trim(),
                        dir = dir.trim(),
                        manager = manager,
                        filename = filename.trim(),
                        hourOfDay = h
                    )
                    save(list + item)
                    url = ""
                    filename = ""
                },
                enabled = selectedServer > 0 && url.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(12)
        if (list.isEmpty()) {
            EmptyState(
                tr("No scheduled downloads", "دانلودی زمان‌بندی نشده"),
                tr("Add a link above and pick an hour.", "یک لینک و ساعت را بالا مشخص کنید."),
                icon = Icons.Rounded.Schedule
            )
        } else {
            list.forEach { item ->
                val serverName = servers.firstOrNull { it.id == item.serverId }?.let { it.name.ifBlank { it.host } } ?: tr("Removed server", "سرور حذف‌شده")
                SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.url, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Text(
                                "$serverName • ${tr("at", "ساعت")} ${trNumber(item.hourOfDay.toLong())}:00 • ${item.manager}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.lastResult.isNotBlank()) {
                                Text(item.lastResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        SwitchRow(
                            title = "",
                            checked = item.enabled,
                            onCheckedChange = { checked -> save(list.map { if (it.id == item.id) it.copy(enabled = checked) else it }) }
                        )
                        IconButton(onClick = { save(list.filter { it.id != item.id }) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"))
                        }
                    }
                }
            }
        }
    }
}

// ---------- Docker manager ----------

@Composable
fun DockerScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf("") }
    var containers by remember { mutableStateOf<List<DockerContainer>>(emptyList()) }
    var images by remember { mutableStateOf<List<DockerImage>>(emptyList()) }
    var stats by remember { mutableStateOf<List<DockerStat>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var imageInput by remember { mutableStateOf("") }
    var runImage by remember { mutableStateOf("") }
    var runName by remember { mutableStateOf("") }
    var runPorts by remember { mutableStateOf("") }
    var runVolumes by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun load() {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.DOCKER_LIST, 35_000) }.getOrNull() }
            if (r == null || r.text.isBlank()) {
                result = tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
            } else {
                version = ServerOpsCommands.dockerVersion(r.text)
                containers = ServerOpsCommands.parseDockerContainers(r.text)
                images = ServerOpsCommands.parseDockerImages(r.text)
                stats = ServerOpsCommands.parseDockerStats(r.text)
                loaded = true
                result = if (version.isBlank()) tr("Docker is not installed on this server.", "داکر روی این سرور نصب نیست.") else null
            }
            busy = false
        }
    }

    fun exec(cmd: String, title: String, reload: Boolean = false) {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, cmd, 120_000) }.getOrNull() }
            result = if (r == null) tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
            else "$title\n${r.text.ifBlank { tr("Done", "انجام شد") }}"
            busy = false
            if (reload) load()
        }
    }

    LaunchedEffect(selectedServer) {
        loaded = false
        containers = emptyList()
        images = emptyList()
        stats = emptyList()
        version = ""
        result = null
        load()
    }

    ToolsPage(
        title = tr("Docker manager", "مدیر داکر"),
        subtitle = tr("Containers, images, live stats, run and cleanup", "کانتینرها، ایمیج‌ها، مصرف لحظه‌ای، اجرا و پاک‌سازی"),
        onBack = onBack
    ) {
        ServerChips(servers = sshServers, selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(8)
        SwitchRow(title = tr("Use sudo", "استفاده از sudo"), checked = useSudo, onCheckedChange = { useSudo = it })
        ToolGap(6)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(tr("Refresh", "بروزرسانی"), { load() }, enabled = !busy, icon = Icons.Rounded.Refresh)
            SoftButton(tr("Install Docker", "نصب داکر"), { exec(ServerOpsCommands.dockerInstall(useSudo), tr("Docker install", "نصب داکر"), reload = true) }, enabled = !busy)
        }
        if (version.isNotBlank()) {
            ToolGap(6)
            Text(version, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ResultBlock(result)
        ToolGap(10)

        SectionCard {
            Text(tr("Run a container", "اجرای کانتینر"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(6)
            AppTextField(runImage, { runImage = it }, tr("Image (e.g. nginx:latest)", "ایمیج (مثل nginx:latest)"))
            ToolGap(6)
            AppTextField(runName, { runName = it }, tr("Container name (optional)", "نام کانتینر (اختیاری)"))
            ToolGap(6)
            AppTextField(runPorts, { runPorts = it }, tr("Ports, comma separated (8080:80)", "پورت‌ها با کاما (8080:80)"))
            ToolGap(6)
            AppTextField(runVolumes, { runVolumes = it }, tr("Volumes, comma separated (/host:/data)", "والیوم‌ها با کاما (/host:/data)"))
            ToolGap(8)
            GradientButton(
                text = tr("Run container", "اجرا"),
                onClick = {
                    exec(ServerOpsCommands.dockerRun(runImage, runName, runPorts, runVolumes, useSudo), tr("Run", "اجرا"), reload = true)
                },
                enabled = !busy && runImage.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(10)

        SectionCard {
            Text(tr("Pull an image", "دریافت ایمیج"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(6)
            AppTextField(imageInput, { imageInput = it }, tr("Image name", "نام ایمیج"))
            ToolGap(8)
            SoftButton(tr("Pull", "دریافت"), { exec(ServerOpsCommands.dockerPull(imageInput, useSudo), tr("Pull", "دریافت"), reload = true) }, enabled = !busy && imageInput.isNotBlank())
        }
        ToolGap(10)

        Text(tr("Containers", "کانتینرها"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        ToolGap(4)
        if (loaded && containers.isEmpty()) {
            Text(tr("No containers", "کانتینری وجود ندارد"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        containers.forEach { c ->
            val stat = stats.firstOrNull { it.name == c.name }
            SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text("${c.image} • ${c.state}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        if (c.ports.isNotBlank()) Text(c.ports, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        if (stat != null) Text("CPU ${stat.cpu} • ${stat.mem}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                ToolGap(6)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (c.running) {
                        SoftButton(tr("Stop", "توقف"), { exec(ServerOpsCommands.dockerAction("stop", c.name, useSudo), c.name, reload = true) }, height = 36, enabled = !busy)
                        SoftButton(tr("Restart", "ری‌استارت"), { exec(ServerOpsCommands.dockerAction("restart", c.name, useSudo), c.name, reload = true) }, height = 36, enabled = !busy)
                    } else {
                        SoftButton(tr("Start", "شروع"), { exec(ServerOpsCommands.dockerAction("start", c.name, useSudo), c.name, reload = true) }, height = 36, enabled = !busy)
                    }
                    SoftButton(tr("Logs", "لاگ‌ها"), { exec(ServerOpsCommands.dockerAction("logs", c.name, useSudo), c.name) }, height = 36, enabled = !busy)
                    SoftButton(tr("Remove", "حذف"), { exec(ServerOpsCommands.dockerAction("rm", c.name, useSudo), c.name, reload = true) }, height = 36, enabled = !busy)
                }
            }
        }
        ToolGap(10)

        if (images.isNotEmpty()) {
            Text(tr("Images", "ایمیج‌ها"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(4)
            SectionCard(padding = 12) {
                images.forEach { img ->
                    ToolLine(img.repository, img.size)
                }
            }
            ToolGap(10)
        }

        SectionCard {
            Text(tr("Cleanup", "پاک‌سازی"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(6)
            PickerRow(
                label = tr("Remove unused Docker data", "حذف داده‌های بی‌استفاده داکر"),
                options = listOf(
                    "system" to tr("System prune", "پاک‌سازی کلی"),
                    "images" to tr("Images", "ایمیج‌ها"),
                    "volumes" to tr("Volumes", "والیوم‌ها"),
                    "builder" to tr("Build cache", "کش بیلد")
                ),
                selected = "",
                onSelect = { what -> exec(ServerOpsCommands.dockerPrune(what, useSudo), tr("Prune", "پاک‌سازی"), reload = true) }
            )
        }
    }
}

// ---------- One-click app installer ----------

@Composable
fun AppInstallerScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var slug by remember { mutableStateOf(ServerOpsCommands.ALL_APPS.first().slug) }
    var domain by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var dbPassword by remember { mutableStateOf("") }
    var adminPassword by remember { mutableStateOf("") }
    var installed by remember { mutableStateOf(ToolSettings.installedApps(context)) }
    val scope = rememberCoroutineScope()
    val app = ServerOpsCommands.ALL_APPS.firstOrNull { it.slug == slug } ?: ServerOpsCommands.ALL_APPS.first()

    fun exec(cmd: String, title: String, onDone: (Boolean) -> Unit = {}) {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, cmd, 300_000) }.getOrNull() }
            result = when {
                r == null -> tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
                r.exitCode == 0 -> "$title\n${r.text.ifBlank { tr("Done", "انجام شد") }}"
                else -> "$title\n${r.text.ifBlank { tr("Operation failed", "عملیات ناموفق بود") }}"
            }
            busy = false
            onDone(r != null && r.exitCode == 0)
        }
    }

    ToolsPage(
        title = tr("One-click app installer", "نصب یک‌کلیکی برنامه"),
        subtitle = tr("Docker Compose apps behind a shared Caddy reverse proxy", "برنامه‌های Docker Compose پشت پروکسی معکوس مشترک Caddy"),
        onBack = onBack
    ) {
        ServerChips(servers = sshServers, selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(8)
        SwitchRow(title = tr("Use sudo", "استفاده از sudo"), checked = useSudo, onCheckedChange = { useSudo = it })
        ToolGap(6)
        SectionCard {
            PickerRow(
                label = tr("App", "برنامه"),
                options = ServerOpsCommands.ALL_APPS.map { it.slug to tr(it.titleEn, it.titleFa) },
                selected = slug,
                onSelect = { slug = it }
            )
            AppTextField(domain, { domain = it }, tr("Domain (e.g. app.example.com)", "دامنه (مثل app.example.com)"))
            ToolGap(6)
            AppTextField(email, { email = it }, tr("Email for SSL/Let's Encrypt", "ایمیل برای SSL"))
            ToolGap(6)
            AppTextField(dbPassword, { dbPassword = it }, tr("Database password (empty = random)", "رمز دیتابیس (خالی = تصادفی)"))
            ToolGap(6)
            AppTextField(adminPassword, { adminPassword = it }, tr("Admin password (empty = random)", "رمز ادمین (خالی = تصادفی)"))
            ToolGap(8)
            GradientButton(
                text = tr("Install on server", "نصب روی سرور"),
                onClick = {
                    val currentSlug = app.slug
                    val dom = domain.trim()
                    exec(
                        ServerOpsCommands.installCommand(app, dom, email, dbPassword, adminPassword, useSudo),
                        tr("Install", "نصب")
                    ) { ok ->
                        if (ok) {
                            val record = InstalledAppRecord(
                                id = UUID.randomUUID().toString(),
                                serverId = selectedServer,
                                slug = currentSlug,
                                domain = dom,
                                installedAt = System.currentTimeMillis()
                            )
                            val next = ToolSettings.installedApps(context) + record
                            ToolSettings.saveInstalledApps(context, next)
                            installed = ToolSettings.installedApps(context)
                        }
                    }
                },
                enabled = !busy && selectedServer > 0 && domain.isNotBlank() && email.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ResultBlock(result)
        ToolGap(12)

        Text(tr("Installed apps", "برنامه‌های نصب‌شده"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        ToolGap(4)
        val mine = installed.filter { it.serverId == selectedServer }
        if (mine.isEmpty()) {
            EmptyState(tr("Nothing installed yet", "هنوز برنامه‌ای نصب نشده"), tr("Pick an app and a domain above.", "برنامه و دامنه را بالا انتخاب کنید."), icon = Icons.Rounded.Extension)
        } else {
            mine.forEach { rec ->
                val info = ServerOpsCommands.ALL_APPS.firstOrNull { it.slug == rec.slug }
                SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(info?.let { tr(it.titleEn, it.titleFa) } ?: rec.slug, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("${rec.domain} • ${Format.date(rec.installedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(
                            onClick = {
                                ToolSettings.saveInstalledApps(context, ToolSettings.installedApps(context).filter { it.id != rec.id })
                                installed = ToolSettings.installedApps(context)
                            }
                        ) { Icon(Icons.Rounded.Delete, contentDescription = tr("Remove from list", "حذف از لیست")) }
                    }
                    if (info != null) {
                        ToolGap(6)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftButton(tr("Uninstall", "حذف از سرور"), {
                                exec(ServerOpsCommands.uninstallCommand(info, useSudo), tr("Uninstall", "حذف"), ) { ok ->
                                    if (ok) {
                                        ToolSettings.saveInstalledApps(context, ToolSettings.installedApps(context).filter { it.id != rec.id })
                                        installed = ToolSettings.installedApps(context)
                                    }
                                }
                            }, height = 36, enabled = !busy)
                        }
                    }
                }
            }
        }
    }
}

// ---------- Let's Encrypt certificates ----------

@Composable
fun CertsScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var domain by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("nginx") }
    var provider by remember { mutableStateOf("cloudflare") }
    var token by remember { mutableStateOf("") }
    var wildcard by rememberSaveable { mutableStateOf(false) }
    var certs by remember { mutableStateOf<List<CertInfo>>(emptyList()) }
    var mountedProvider by remember { mutableStateOf("cloudflare") }
    var statusText by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun exec(cmd: String, title: String) {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, cmd, 240_000) }.getOrNull() }
            result = when {
                r == null -> tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
                else -> "$title\n${r.text.ifBlank { tr("Done", "انجام شد") }}"
            }
            busy = false
        }
    }

    fun loadCerts() {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.LE_LIST, 30_000) }.getOrNull() }
            certs = ServerOpsCommands.parseCertificates(r?.text.orEmpty())
            if (r == null) result = tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
            busy = false
        }
    }

    LaunchedEffect(selectedServer) {
        certs = emptyList()
        statusText = null
        result = null
        loadCerts()
    }

    ToolsPage(
        title = tr("Let's Encrypt certificates", "گواهی‌های Let's Encrypt"),
        subtitle = tr("Free SSL certificates with automatic renewal", "گواهی SSL رایگان با تمدید خودکار"),
        onBack = onBack
    ) {
        ServerChips(servers = sshServers, selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(8)
        SwitchRow(title = tr("Use sudo", "استفاده از sudo"), checked = useSudo, onCheckedChange = { useSudo = it })
        ToolGap(6)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(tr("Install certbot", "نصب certbot"), {
                exec(ServerOpsCommands.certbotInstall(mountedProvider, useSudo), tr("Install certbot", "نصب certbot"))
            }, enabled = !busy)
            SoftButton(tr("Status", "وضعیت"), {
                val s = sshServers.firstOrNull { it.id == selectedServer } ?: return@SoftButton
                if (busy) return@SoftButton
                busy = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.leStatus(useSudo), 30_000) }.getOrNull() }
                    statusText = r?.text?.ifBlank { tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.") } ?: tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
                    busy = false
                }
            }, enabled = !busy)
        }
        statusText?.let { ResultBlock(it) }
        ToolGap(10)

        SectionCard {
            PickerRow(
                label = tr("Certificate type", "نوع گواهی"),
                options = listOf("single" to tr("Single domain", "یک دامنه"), "wildcard" to tr("Wildcard (*.domain)", "وایلدکارد (*.domain)")),
                selected = if (wildcard) "wildcard" else "single",
                onSelect = { wildcard = it == "wildcard" }
            )
            AppTextField(domain, { domain = it }, if (wildcard) tr("Domain (example.com)", "دامنه (example.com)") else tr("Domain (example.com / www.example.com)", "دامنه (example.com)"))
            ToolGap(6)
            AppTextField(email, { email = it }, tr("Email", "ایمیل"))
            ToolGap(6)
            if (wildcard) {
                PickerRow(
                    label = tr("DNS provider", "ارائه‌دهنده DNS"),
                    options = listOf("cloudflare" to "Cloudflare", "digitalocean" to "DigitalOcean", "duckdns" to "DuckDNS"),
                    selected = provider,
                    onSelect = { provider = it; mountedProvider = it }
                )
                AppTextField(token, { token = it }, tr("DNS API token", "توکن API دی‌ان‌اس"), isPassword = true, passwordVisible = true)
                ToolGap(8)
                GradientButton(
                    text = tr("Issue wildcard certificate", "گرفتن گواهی وایلدکارد"),
                    onClick = { exec(ServerOpsCommands.leWildcard(domain, email, provider, token, useSudo), tr("Wildcard certificate", "گواهی وایلدکارد")) },
                    enabled = !busy && domain.isNotBlank() && email.isNotBlank() && token.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                PickerRow(
                    label = tr("Validation method", "روش اعتبارسنجی"),
                    options = listOf("nginx" to "Nginx", "standalone" to tr("Standalone (port 80 must be free)", "استندالون (پورت ۸۰ باید آزاد باشد)")),
                    selected = mode,
                    onSelect = { mode = it }
                )
                GradientButton(
                    text = tr("Issue certificate", "گرفتن گواهی"),
                    onClick = { exec(ServerOpsCommands.leSingle(domain, email, mode, useSudo), tr("Certificate", "گواهی")) },
                    enabled = !busy && domain.isNotBlank() && email.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(tr("Renew now", "تمدید گواهی‌ها"), { exec(ServerOpsCommands.leRenew(false, useSudo), tr("Renew", "تمدید")) }, enabled = !busy)
                SoftButton(tr("Force renew", "تمدید اجباری"), { exec(ServerOpsCommands.leRenew(true, useSudo), tr("Renew", "تمدید")) }, enabled = !busy)
            }
        }
        ResultBlock(result)
        ToolGap(10)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Certificates", "گواهی‌ها"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = { loadCerts() }, enabled = !busy) { Icon(Icons.Rounded.Refresh, contentDescription = tr("Refresh", "بروزرسانی")) }
        }
        if (certs.isEmpty()) {
            Text(tr("No certificates found", "گواهی‌ای پیدا نشد"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        certs.forEach { c ->
            SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                Text(c.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(c.domains, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(c.expires, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---------- Traffic & connections ----------

@Composable
fun TrafficScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var ifaces by remember { mutableStateOf<List<String>>(emptyList()) }
    var iface by rememberSaveable { mutableStateOf("") }
    var snapshot by remember { mutableStateOf<TrafficSnapshot?>(null) }
    var vnstat by remember { mutableStateOf<VnstatSummary?>(null) }
    var autoRefresh by rememberSaveable { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    fun loadInterfaces() {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.TRAFFIC_IFACES, 20_000) }.getOrNull() }
            val list = ServerOpsCommands.parseInterfaces(r?.text.orEmpty())
            ifaces = list
            if (iface.isBlank() || iface !in list) {
                iface = list.firstOrNull { it == "eth0" } ?: list.firstOrNull { it != "lo" } ?: list.firstOrNull().orEmpty()
            }
        }
    }

    fun loadVnstat() {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.vnstatInfoCommand(useSudo), 30_000) }.getOrNull() }
            val v = ServerOpsCommands.parseVnstat(r?.text.orEmpty())
            vnstat = v
            if (v.iface.isBlank()) result = tr("vnStat is not installed or has no data yet.", "vnStat نصب نیست یا هنوز داده‌ای ندارد.")
            busy = false
        }
    }

    LaunchedEffect(selectedServer) {
        snapshot = null
        vnstat = null
        result = null
        loadInterfaces()
    }

    LaunchedEffect(selectedServer, iface, autoRefresh) {
        if (!autoRefresh) return@LaunchedEffect
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return@LaunchedEffect
        while (isActive) {
            val snap = withContext(Dispatchers.IO) {
                runCatching {
                    val r = SshManager.exec(s, ServerOpsCommands.trafficSample(iface), 20_000)
                    ServerOpsCommands.parseTraffic(r.text, iface)
                }.getOrNull()
            }
            if (snap != null) snapshot = snap
            delay(2_000)
        }
    }

    ToolsPage(
        title = tr("Traffic & connections", "ترافیک و اتصال‌ها"),
        subtitle = tr("Live speed, socket counts, vnStat bandwidth and monthly usage", "سرعت لحظه‌ای، تعداد اتصال‌ها، آمار vnStat و مصرف ماهانه"),
        onBack = onBack
    ) {
        ServerChips(servers = sshServers, selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(8)
        SwitchRow(title = tr("Use sudo for vnStat", "استفاده از sudo برای vnStat"), checked = useSudo, onCheckedChange = { useSudo = it })
        SwitchRow(title = tr("Live refresh (every 2s)", "بروزرسانی زنده (هر ۲ ثانیه)"), checked = autoRefresh, onCheckedChange = { autoRefresh = it })
        if (ifaces.isNotEmpty()) {
            ToolGap(4)
            PickerRow(
                label = tr("Interface", "اینترفیس"),
                options = ifaces.map { it to it },
                selected = iface,
                onSelect = { iface = it }
            )
        }
        val snap = snapshot
        if (snap != null) {
            ToolGap(8)
            SectionCard {
                Text(tr("Live", "لحظه‌ای"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                ToolGap(4)
                ToolLine(tr("Download speed", "سرعت دانلود"), Format.speed(snap.rxSpeed))
                ToolLine(tr("Upload speed", "سرعت آپلود"), Format.speed(snap.txSpeed))
                ToolLine(tr("Received total", "کل دریافت"), Format.size(snap.rxTotal))
                ToolLine(tr("Sent total", "کل ارسال"), Format.size(snap.txTotal))
                ToolLine(tr("Established", "اتصال‌های برقرار"), trNumber(snap.established))
                ToolLine(tr("Listening", "در حال گوش‌دادن"), trNumber(snap.listening))
                ToolLine(tr("Time wait", "Time wait"), trNumber(snap.timeWait))
                if (snap.connections.isNotEmpty()) {
                    ToolGap(6)
                    OutputBlock(snap.connections.take(15).joinToString("\n"))
                }
            }
        }
        ToolGap(10)

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("vnStat bandwidth", "آمار پهنای باند vnStat"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            }
            ToolGap(6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(tr("Load vnStat", "خواندن vnStat"), { loadVnstat() }, enabled = !busy)
                SoftButton(tr("Install vnStat", "نصب vnStat"), {
                    val s = sshServers.firstOrNull { it.id == selectedServer } ?: return@SoftButton
                    if (busy) return@SoftButton
                    busy = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.VNSTAT_INSTALL, 180_000) }.getOrNull() }
                        result = r?.text?.ifBlank { tr("Done", "انجام شد") } ?: tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
                        busy = false
                    }
                }, enabled = !busy)
            }
            val v = vnstat
            if (v != null && v.iface.isNotBlank()) {
                ToolGap(8)
                ToolLine(tr("Interface", "اینترفیس"), v.iface)
                ToolLine(tr("Today", "امروز"), "${Format.size(v.todayRx)} ↓ / ${Format.size(v.todayTx)} ↑")
                ToolLine(tr("This month", "این ماه"), "${Format.size(v.monthRx)} ↓ / ${Format.size(v.monthTx)} ↑")
                ToolLine(tr("Total", "مجموع"), "${Format.size(v.totalRx)} ↓ / ${Format.size(v.totalTx)} ↑")
                if (v.days.isNotEmpty()) {
                    ToolGap(6)
                    Text(tr("Last days (down / up)", "روزهای اخیر (دانلود / آپلود)"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    v.days.takeLast(10).forEach { d ->
                        ToolLine(d.day, "${Format.size(d.rxBytes)} / ${Format.size(d.txBytes)}")
                    }
                }
            }
        }
        ResultBlock(result)
    }
}

// ---------- Disks & cleanup ----------

@Composable
fun DiskScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var disks by remember { mutableStateOf<List<DiskMount>>(emptyList()) }
    var du by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var logs by remember { mutableStateOf<List<String>>(emptyList()) }
    var extra by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    fun load() {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.DISK_LIST, 40_000) }.getOrNull() }
            if (r == null || r.text.isBlank()) {
                result = tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
            } else {
                disks = ServerOpsCommands.parseDisks(r.text)
                du = ServerOpsCommands.diskDu(r.text)
                logs = ServerOpsCommands.diskLogs(r.text)
                extra = ServerOpsCommands.diskExtra(r.text)
                loaded = true
                result = null
            }
            busy = false
        }
    }

    fun clean(target: String) {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.cleanupCommand(target, useSudo), 180_000) }.getOrNull() }
            result = r?.text?.ifBlank { tr("Done", "انجام شد") } ?: tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
            busy = false
            load()
        }
    }

    LaunchedEffect(selectedServer) {
        loaded = false
        disks = emptyList()
        du = emptyList()
        logs = emptyList()
        extra = emptyMap()
        result = null
        load()
    }

    ToolsPage(
        title = tr("Disks & cleanup", "دیسک و پاک‌سازی"),
        subtitle = tr("Disk usage, big folders, large logs and safe cleanup", "مصرف دیسک، پوشه‌های بزرگ، لاگ‌های حجیم و پاک‌سازی امن"),
        onBack = onBack
    ) {
        ServerChips(servers = sshServers, selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(8)
        SwitchRow(title = tr("Use sudo", "استفاده از sudo"), checked = useSudo, onCheckedChange = { useSudo = it })
        ToolGap(6)
        SoftButton(tr("Refresh", "بروزرسانی"), { load() }, enabled = !busy, icon = Icons.Rounded.Refresh)
        ResultBlock(result)
        ToolGap(10)

        if (disks.isNotEmpty()) {
            SectionCard {
                Text(tr("Mounted disks", "دیسک‌های مانت‌شده"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                ToolGap(4)
                disks.forEach { d ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.mount, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${trNumber(d.percent.toLong())}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(progress = { (d.percent / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                        Text(
                            "${Format.size(d.usedKb * 1024)} / ${Format.size(d.sizeKb * 1024)} • ${tr("free", "آزاد")} ${Format.size(d.availKb * 1024)} • ${d.device}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            ToolGap(10)
        }

        if (du.isNotEmpty()) {
            SectionCard {
                Text(tr("Largest root folders", "بزرگ‌ترین پوشه‌های ریشه"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                ToolGap(4)
                du.forEach { (path, size) -> ToolLine(path, size) }
            }
            ToolGap(10)
        }

        if (logs.isNotEmpty()) {
            SectionCard {
                Text(tr("Large logs (over 50 MB)", "لاگ‌های بزرگ (بیش از ۵۰ مگابایت)"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                ToolGap(4)
                OutputBlock(logs.joinToString("\n"))
            }
            ToolGap(10)
        }

        if (loaded && extra.isNotEmpty()) {
            SectionCard {
                Text(tr("Details", "جزئیات"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                ToolGap(4)
                listOf("INODES", "JOURNAL", "APT", "DOCKER").forEach { key ->
                    val lines = extra[key].orEmpty()
                    if (lines.isNotEmpty()) {
                        Text(key, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutputBlock(lines.take(12).joinToString("\n"))
                        ToolGap(6)
                    }
                }
            }
            ToolGap(10)
        }

        SectionCard {
            Text(tr("Safe cleanup", "پاک‌سازی امن"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(6)
            PickerRow(
                label = tr("Choose what to clean", "چه چیزی پاک شود؟"),
                options = listOf(
                    "apt" to tr("APT cache", "کش APT"),
                    "journal" to tr("Journal (3+ days)", "ژورنال (بیش از ۳ روز)"),
                    "logs" to tr("Old logs", "لاگ‌های قدیمی"),
                    "tmp" to tr("Old temp files", "فایل‌های موقت قدیمی"),
                    "docker" to tr("Docker unused", "داده‌های بی‌استفاده داکر"),
                    "pipcache" to tr("Pip/npm cache", "کش pip/npm")
                ),
                selected = "",
                onSelect = { clean(it) }
            )
        }
    }
}

// ---------- Batch operations ----------

@Composable
fun BatchScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedIds by remember { mutableStateOf(ToolSettings.batchServerIds(context).filter { id -> sshServers.any { it.id == id } }.toSet()) }
    var command by remember { mutableStateOf("") }
    var useSudo by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val scope = rememberCoroutineScope()

    fun toggle(id: Long, checked: Boolean) {
        val next = if (checked) selectedIds + id else selectedIds - id
        selectedIds = next
        ToolSettings.saveBatchServerIds(context, next.toList())
    }

    fun runBatch() {
        val text = command.trim()
        if (text.isBlank() || busy) return
        val targets = sshServers.filter { it.id in selectedIds }
        if (targets.isEmpty()) return
        busy = true
        results = emptyList()
        val cmd = if (useSudo) SshManager.privileged(text, true) else text
        scope.launch {
            results = coroutineScope {
                targets.map { s ->
                    async(Dispatchers.IO) {
                        val r = runCatching { SshManager.exec(s, cmd, 90_000) }.getOrNull()
                        val name = s.name.ifBlank { s.host }
                        name to (r?.text?.ifBlank { null } ?: tr("No output", "خروجی ندارد"))
                    }
                }.awaitAll()
            }
            busy = false
        }
    }

    ToolsPage(
        title = tr("Batch operations", "عملیات گروهی"),
        subtitle = tr("Run one command on several servers at the same time", "اجرای یک دستور روی چند سرور به‌صورت هم‌زمان"),
        onBack = onBack
    ) {
        Text(tr("Target servers", "سرورهای هدف"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        ToolGap(4)
        if (sshServers.isEmpty()) {
            Text(tr("Add an SSH server first", "ابتدا یک سرور SSH اضافه کنید"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SectionCard(padding = 12) {
            sshServers.forEach { s ->
                SwitchRow(
                    title = s.name.ifBlank { s.host },
                    subtitle = "${s.username}@${s.host}",
                    checked = s.id in selectedIds,
                    onCheckedChange = { toggle(s.id, it) }
                )
            }
        }
        ToolGap(8)
        SwitchRow(title = tr("Run with sudo", "اجرا با sudo"), checked = useSudo, onCheckedChange = { useSudo = it })
        ToolGap(8)
        SectionCard {
            AppTextField(command, { command = it }, tr("Command (one line or script)", "دستور (یک خط یا اسکریپت)"), singleLine = false, minLines = 3)
            ToolGap(8)
            GradientButton(
                text = if (busy) tr("Running…", "در حال اجرا…") else tr("Run on ${trNumber(selectedIds.size.toLong())} servers", "اجرا روی ${trNumber(selectedIds.size.toLong())} سرور"),
                onClick = { runBatch() },
                enabled = !busy && selectedIds.isNotEmpty() && command.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                tr("Commands run directly on your own servers. Review before running destructive commands.", "دستورها مستقیم روی سرورهای خودتان اجرا می‌شوند. پیش از دستور مخرب بازبینی کنید."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        ToolGap(10)
        results.forEach { (name, out) ->
            SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                OutputBlock(out.take(4000))
            }
        }
    }
}

// ---------- Command snippets ----------

@Composable
fun SnippetsScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var list by remember { mutableStateOf(ToolSettings.snippets(context)) }
    var title by remember { mutableStateOf("") }
    var command by remember { mutableStateOf("") }
    var onlyThisServer by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun save(next: List<CommandSnippet>) {
        ToolSettings.saveSnippets(context, next)
        list = ToolSettings.snippets(context)
    }

    fun run(snippet: CommandSnippet) {
        val serverId = if (snippet.serverId > 0L) snippet.serverId else selectedServer
        val s = sshServers.firstOrNull { it.id == serverId }
        if (s == null) {
            result = tr("Select a server first", "ابتدا یک سرور انتخاب کنید")
            return
        }
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, snippet.command, 90_000) }.getOrNull() }
            result = "${snippet.title}\n${r?.text?.ifBlank { tr("Done", "انجام شد") } ?: tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")}"
            busy = false
            save(list.map { if (it.id == snippet.id) it.copy(lastRunAt = System.currentTimeMillis()) else it })
        }
    }

    ToolsPage(
        title = tr("Command snippets", "دستورهای ذخیره‌شده"),
        subtitle = tr("Save reusable server commands and run them with one tap", "ذخیره دستورهای پرکاربرد و اجرای آن‌ها با یک لمس"),
        onBack = onBack
    ) {
        ServerChips(servers = sshServers, selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(10)
        SectionCard {
            AppTextField(title, { title = it }, tr("Title", "عنوان"))
            ToolGap(6)
            AppTextField(command, { command = it }, tr("Command", "دستور"), singleLine = false, minLines = 2)
            ToolGap(6)
            SwitchRow(
                title = tr("Only run on the selected server", "فقط روی سرور انتخاب‌شده اجرا شود"),
                checked = onlyThisServer,
                onCheckedChange = { onlyThisServer = it }
            )
            ToolGap(8)
            GradientButton(
                text = tr("Save snippet", "ذخیره دستور"),
                onClick = {
                    val item = CommandSnippet(
                        id = UUID.randomUUID().toString(),
                        title = title.trim(),
                        command = command.trim(),
                        serverId = if (onlyThisServer) selectedServer else 0L,
                        createdAt = System.currentTimeMillis()
                    )
                    save(list + item)
                    title = ""
                    command = ""
                },
                enabled = title.isNotBlank() && command.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ResultBlock(result)
        ToolGap(12)
        if (list.isEmpty()) {
            EmptyState(tr("No snippets", "دستوری ذخیره نشده"), tr("Add a command above.", "یک دستور بالا اضافه کنید."), icon = Icons.Rounded.Terminal)
        } else {
            list.forEach { item ->
                val serverName = if (item.serverId > 0L)
                    servers.firstOrNull { it.id == item.serverId }?.let { it.name.ifBlank { it.host } } ?: tr("Removed server", "سرور حذف‌شده")
                else tr("Any server", "هر سرور")
                SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(item.command, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            Text(serverName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { save(list.filter { it.id != item.id }) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"))
                        }
                    }
                    ToolGap(6)
                    SoftButton(tr("Run", "اجرا"), { run(item) }, enabled = !busy, icon = Icons.Rounded.PlayArrow, height = 36)
                }
            }
        }
    }
}

// ---------- Rsync & rclone sync ----------

@Composable
fun TransferSyncScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val sshServers = remember(servers) { sshOnly(servers) }
    var selectedServer by rememberSaveable { mutableStateOf(sshServers.firstOrNull()?.id ?: -1L) }
    var useSudo by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var hasRclone by remember { mutableStateOf(false) }
    var hasRsync by remember { mutableStateOf(false) }
    var detectedRemotes by remember { mutableStateOf<List<String>>(emptyList()) }
    var saved by remember { mutableStateOf(ToolSettings.rcloneRemotes(context)) }

    // rclone remote creation
    var remoteName by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("s3") }
    var accessKey by remember { mutableStateOf("") }
    var secretKey by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }

    // sync
    var src by remember { mutableStateOf("") }
    var syncMode by remember { mutableStateOf("sync") }
    var dest by remember { mutableStateOf("") }
    var dryRun by rememberSaveable { mutableStateOf(true) }
    var remote by remember { mutableStateOf("") }
    var rsyncSrc by remember { mutableStateOf("") }
    var rsyncDest by remember { mutableStateOf("") }
    var rsyncDelete by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val allRemotes = remember(detectedRemotes, saved, selectedServer) {
        (detectedRemotes + saved.filter { it.serverId == selectedServer }.map { it.name }).distinct()
    }

    fun detect() {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, ServerOpsCommands.SYNC_DETECT, 25_000) }.getOrNull() }
            val (rclone, rsync, remotes) = ServerOpsCommands.parseSyncDetect(r?.text.orEmpty())
            hasRclone = rclone
            hasRsync = rsync
            detectedRemotes = remotes
            if (remote.isBlank() || remote !in remotes) remote = remotes.firstOrNull().orEmpty()
            if (r == null) result = tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
        }
    }

    fun exec(cmd: String, title: String, reload: Boolean = false) {
        val s = sshServers.firstOrNull { it.id == selectedServer } ?: return
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { SshManager.exec(s, cmd, 300_000) }.getOrNull() }
            result = when {
                r == null -> tr("Could not connect to the server.", "اتصال به سرور برقرار نشد.")
                else -> "$title\n${r.text.ifBlank { tr("Done", "انجام شد") }}"
            }
            busy = false
            if (reload) detect()
        }
    }

    LaunchedEffect(selectedServer) {
        hasRclone = false
        hasRsync = false
        detectedRemotes = emptyList()
        result = null
        detect()
    }

    ToolsPage(
        title = tr("Rsync & rclone sync", "همگام‌سازی rsync و rclone"),
        subtitle = tr("Sync folders to S3, Backblaze B2, Google Drive or another server", "همگام‌سازی پوشه با S3، Backblaze B2، گوگل‌درایو یا سرور دیگر"),
        onBack = onBack
    ) {
        ServerChips(servers = sshServers, selectedId = selectedServer, onSelect = { selectedServer = it })
        ToolGap(8)
        SwitchRow(title = tr("Use sudo", "استفاده از sudo"), checked = useSudo, onCheckedChange = { useSudo = it })
        ToolGap(6)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(tr("Refresh", "بروزرسانی"), { detect() }, enabled = !busy, icon = Icons.Rounded.Refresh)
            SoftButton(tr("Install rclone + rsync", "نصب rclone و rsync"), { exec(ServerOpsCommands.syncInstall(useSudo), tr("Install", "نصب"), reload = true) }, enabled = !busy)
        }
        ToolGap(6)
        Text(
            "rclone: ${if (hasRclone) tr("installed", "نصب") else tr("not installed", "نصب نیست")} • rsync: ${if (hasRsync) tr("installed", "نصب") else tr("not installed", "نصب نیست")}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ResultBlock(result)
        ToolGap(10)

        SectionCard {
            Text(tr("New rclone remote", "ریموت جدید rclone"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(6)
            PickerRow(
                label = tr("Provider", "ارائه‌دهنده"),
                options = listOf("s3" to "S3", "b2" to "Backblaze B2", "drive" to "Google Drive"),
                selected = provider,
                onSelect = { provider = it }
            )
            AppTextField(remoteName, { remoteName = it }, tr("Remote name (letters, digits, -)", "نام ریموت (حروف، رقم، -)"))
            ToolGap(6)
            if (provider == "drive") {
                AppTextField(token, { token = it }, tr("OAuth token JSON (from rclone authorize)", "توکن OAuth (از rclone authorize)"))
            } else {
                AppTextField(accessKey, { accessKey = it }, if (provider == "b2") tr("Account ID / key ID", "Account ID / key ID") else tr("Access key", "Access key"))
                ToolGap(6)
                AppTextField(secretKey, { secretKey = it }, if (provider == "b2") tr("Application key", "Application key") else tr("Secret key", "Secret key"), isPassword = true, passwordVisible = true)
                if (provider == "s3") {
                    ToolGap(6)
                    AppTextField(endpoint, { endpoint = it }, tr("Endpoint (https://...)", "Endpoint (https://...)"))
                    ToolGap(6)
                    AppTextField(region, { region = it }, tr("Region", "Region"))
                }
            }
            ToolGap(8)
            GradientButton(
                text = tr("Create remote", "ساخت ریموت"),
                onClick = {
                    exec(
                        ServerOpsCommands.rcloneCreate(remoteName, provider, accessKey, secretKey, endpoint, region, token),
                        tr("Create remote", "ساخت ریموت"),
                        reload = true
                    )
                },
                enabled = !busy && remoteName.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(10)

        if (allRemotes.isNotEmpty()) {
            SectionCard {
                Text(tr("Remotes", "ریموت‌ها"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                ToolGap(4)
                allRemotes.forEach { name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            exec(ServerOpsCommands.rcloneDeleteRemote(name), tr("Delete remote", "حذف ریموت"), reload = true)
                        }, enabled = !busy) { Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف")) }
                    }
                }
            }
            ToolGap(10)
        }

        SectionCard {
            Text(tr("rclone sync / copy", "همگام‌سازی rclone"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(6)
            AppTextField(src, { src = it }, tr("Source folder on server (e.g. /var/www)", "پوشه مبدأ روی سرور (مثل /var/www)"))
            ToolGap(6)
            if (allRemotes.isNotEmpty()) {
                PickerRow(
                    label = tr("Remote", "ریموت"),
                    options = allRemotes.map { it to it },
                    selected = remote,
                    onSelect = { remote = it }
                )
            } else {
                Text(tr("Create a remote first", "ابتدا یک ریموت بسازید"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppTextField(dest, { dest = it }, tr("Destination path in remote", "مسیر مقصد در ریموت"))
            ToolGap(6)
            PickerRow(
                label = tr("Mode", "حالت"),
                options = listOf("sync" to tr("Sync (mirror, deletes extra)", "همگام (آینه، اضافه‌ها حذف می‌شوند)"), "copy" to tr("Copy (adds only)", "کپی (فقط اضافه می‌کند)")),
                selected = syncMode,
                onSelect = { syncMode = it }
            )
            SwitchRow(title = tr("Dry run (test only)", "اجرای آزمایشی"), checked = dryRun, onCheckedChange = { dryRun = it })
            ToolGap(8)
            GradientButton(
                text = tr("Run rclone", "اجرای rclone"),
                onClick = { exec(ServerOpsCommands.rcloneSync(src, remote, dest, syncMode, dryRun), tr("rclone", "rclone")) },
                enabled = !busy && hasRclone && src.isNotBlank() && remote.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(10)

        SectionCard {
            Text(tr("rsync", "rsync"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            ToolGap(6)
            AppTextField(rsyncSrc, { rsyncSrc = it }, tr("Source path or user@host:/path", "مسیر مبدأ یا user@host:/path"))
            ToolGap(6)
            AppTextField(rsyncDest, { rsyncDest = it }, tr("Destination path or user@host:/path", "مسیر مقصد یا user@host:/path"))
            ToolGap(6)
            SwitchRow(title = tr("Delete extras at destination", "حذف فایل‌های اضافه در مقصد"), checked = rsyncDelete, onCheckedChange = { rsyncDelete = it })
            SwitchRow(title = tr("Dry run (test only)", "اجرای آزمایشی"), checked = dryRun, onCheckedChange = { dryRun = it })
            ToolGap(8)
            GradientButton(
                text = tr("Run rsync", "اجرای rsync"),
                onClick = { exec(ServerOpsCommands.rsyncRun(rsyncSrc, rsyncDest, rsyncDelete, dryRun, useSudo), tr("rsync", "rsync")) },
                enabled = !busy && hasRsync && rsyncSrc.isNotBlank() && rsyncDest.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

