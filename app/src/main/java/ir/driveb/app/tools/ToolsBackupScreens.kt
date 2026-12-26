package ir.driveb.app.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ir.driveb.app.App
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun BackupScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    var selectedServer by remember { mutableStateOf(servers.firstOrNull()?.id ?: -1L) }
    var remotePath by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var schedules by remember { mutableStateOf(ToolSettings.schedules(context)) }
    var files by remember { mutableStateOf(listFiles(ToolSettings.backupDir(context))) }
    var hour by remember { mutableStateOf("3") }
    var schedPath by remember { mutableStateOf("/") }

    LaunchedEffect(selectedServer) {
        val s = servers.firstOrNull { it.id == selectedServer }
        if (s != null && remotePath.isBlank()) remotePath = s.initialPath.ifBlank { "/" }
    }

    fun saveSchedules(next: List<ScheduledBackup>) {
        ToolSettings.saveSchedules(context, next)
        schedules = ToolSettings.schedules(context)
    }

    fun runBackup(serverId: Long, path: String, completion: (String) -> Unit) {
        if (busy) return
        val server = servers.firstOrNull { it.id == serverId } ?: return
        busy = true
        result = null
        progress = tr("Starting...", "در حال شروع...")
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val (file, count) = BackupManager.backupServer(server, path, ToolSettings.backupDir(context)) { p ->
                        progress = p
                    }
                    tr("Backup saved: ${file.name} (${trNumber(count.toLong())} files)", "پشتیبان ذخیره شد: ${file.name} (${trNumber(count.toLong())} فایل)")
                }.getOrElse { it.message ?: tr("Backup failed", "پشتیبان‌گیری ناموفق بود") }
            }
            files = listFiles(ToolSettings.backupDir(context))
            progress = ""
            result = outcome
            busy = false
            completion(outcome)
        }
    }

    ToolsPage(
        title = tr("Server backup", "پشتیبان‌گیری از سرور"),
        onBack = onBack,
        subtitle = tr("Downloads a whole folder as a ZIP into the phone's Backups folder", "یک پوشه کامل را به‌صورت ZIP در پوشه Backups گوشی ذخیره می‌کند")
    ) {
        SectionCard {
            Text(tr("One-click backup", "پشتیبان یک‌مرحله‌ای"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            ServerChips(servers = servers, selectedId = selectedServer, onSelect = { selectedServer = it })
            ToolGap(8)
            AppTextField(value = remotePath, onValueChange = { remotePath = it }, label = tr("Folder on the server", "پوشه روی سرور"))
            ToolGap(10)
            GradientButton(
                text = if (busy) tr("Backing up...", "در حال پشتیبان‌گیری...") else tr("Backup now", "پشتیبان‌گیری الان"),
                onClick = { runBackup(selectedServer, remotePath) { } },
                enabled = selectedServer > 0L && !busy,
                modifier = Modifier.fillMaxWidth()
            )
            if (progress.isNotBlank()) {
                ToolGap(8)
                Text(progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            result?.let {
                ToolGap(8)
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }

        ToolGap(14)
        SectionCard {
            Text(tr("Scheduled daily backup", "پشتیبان زمان‌بندی‌شده روزانه"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            ServerChips(servers = servers, selectedId = selectedServer, onSelect = { selectedServer = it })
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(
                    value = hour,
                    onValueChange = { hour = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = tr("Hour (0-23)", "ساعت (۰-۲۳)"),
                    modifier = Modifier.weight(1f)
                )
                AppTextField(
                    value = schedPath,
                    onValueChange = { schedPath = it },
                    label = tr("Folder", "پوشه"),
                    modifier = Modifier.weight(2f)
                )
            }
            ToolGap(10)
            SoftButton(
                text = tr("Add schedule", "افزودن زمان‌بندی"),
                onClick = {
                    val h = hour.toIntOrNull()?.coerceIn(0, 23) ?: 3
                    saveSchedules(
                        schedules + ScheduledBackup(
                            id = UUID.randomUUID().toString(),
                            serverId = selectedServer,
                            remotePath = schedPath.ifBlank { "/" },
                            hourOfDay = h
                        )
                    )
                },
                enabled = selectedServer > 0L,
                modifier = Modifier.fillMaxWidth()
            )
        }

        ToolGap(10)
        if (schedules.isEmpty()) {
            Text(
                tr("No scheduled backups yet", "هنوز پشتیبان زمان‌بندی‌شده‌ای نیست"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        schedules.forEach { s ->
            val server = servers.firstOrNull { it.id == s.serverId }
            SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            server?.name?.ifBlank { server.host } ?: tr("Server #${s.serverId}", "سرور ${trNumber(s.serverId)}"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            tr("Daily at ${s.hourOfDay}:00 • ${s.remotePath}", "روزانه ساعت ${trNumber(s.hourOfDay)}:۰۰ • ${s.remotePath}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { saveSchedules(schedules.filter { it.id != s.id }) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
                SwitchRow(
                    title = tr("Enabled", "فعال"),
                    checked = s.enabled,
                    onCheckedChange = { on -> saveSchedules(schedules.map { if (it.id == s.id) it.copy(enabled = on) else it }) }
                )
                if (s.lastRunAt > 0L) {
                    ToolLine(tr("Last run", "آخرین اجرا"), Format.date(s.lastRunAt))
                }
                if (s.lastResult.isNotBlank()) {
                    Text(s.lastResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ToolGap(6)
                SoftButton(
                    text = tr("Run now", "اجرای الان"),
                    onClick = {
                        runBackup(s.serverId, s.remotePath) { outcome ->
                            saveSchedules(
                                ToolSettings.schedules(context).map {
                                    if (it.id == s.id) it.copy(lastRunAt = System.currentTimeMillis(), lastResult = outcome) else it
                                }
                            )
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        ToolGap(14)
        SectionCard {
            Text(tr("Saved backups on this phone", "پشتیبان‌های ذخیره‌شده روی گوشی"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            if (files.isEmpty()) {
                Text(tr("No backups yet", "هنوز پشتیبانی ذخیره نشده"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            files.forEach { f ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { shareFileFromTools(context, f, "application/zip") }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Text(
                            "${Format.size(f.length())} • ${Format.date(f.lastModified())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        f.delete()
                        files = listFiles(ToolSettings.backupDir(context))
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

private fun listFiles(dir: File): List<File> =
    (dir.listFiles() ?: emptyArray()).filter { it.isFile }.sortedByDescending { it.lastModified() }

@Composable
fun SyncScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pairs by remember { mutableStateOf(ToolSettings.syncPairs(context)) }
    var selectedServer by remember { mutableStateOf(servers.firstOrNull()?.id ?: -1L) }
    var remotePath by remember { mutableStateOf("/") }
    var localPath by remember { mutableStateOf(ToolSettings.defaultAutoUploadDir(context)) }
    var busyId by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }

    fun save(next: List<SyncPair>) {
        ToolSettings.saveSyncPairs(context, next)
        pairs = ToolSettings.syncPairs(context)
    }

    fun sync(pair: SyncPair) {
        if (busyId.isNotBlank()) return
        val server = servers.firstOrNull { it.id == pair.serverId } ?: return
        busyId = pair.id
        progress = tr("Starting...", "در حال شروع...")
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { BackupManager.twoWaySync(server, pair.remotePath, pair.localPath) { p -> progress = p } }
                    .getOrElse { it.message ?: tr("Sync failed", "همگام‌سازی ناموفق بود") }
            }
            progress = ""
            busyId = ""
            save(ToolSettings.syncPairs(context).map {
                if (it.id == pair.id) it.copy(lastSyncAt = System.currentTimeMillis(), lastResult = outcome) else it
            })
        }
    }

    ToolsPage(
        title = tr("Two-way sync", "همگام‌سازی دوطرفه"),
        onBack = onBack,
        subtitle = tr("Newer files are copied in both directions between a server folder and a phone folder", "فایل‌های جدیدتر بین پوشه سرور و پوشه گوشی در هر دو جهت کپی می‌شوند")
    ) {
        SectionCard {
            Text(tr("New sync pair", "جفت همگام جدید"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            ServerChips(servers = servers, selectedId = selectedServer, onSelect = { selectedServer = it })
            ToolGap(8)
            AppTextField(value = remotePath, onValueChange = { remotePath = it }, label = tr("Server folder", "پوشه سرور"))
            ToolGap(8)
            AppTextField(value = localPath, onValueChange = { localPath = it }, label = tr("Phone folder path", "مسیر پوشه گوشی"))
            ToolGap(10)
            GradientButton(
                text = tr("Add sync pair", "افزودن جفت همگام"),
                onClick = {
                    save(
                        pairs + SyncPair(
                            id = UUID.randomUUID().toString(),
                            serverId = selectedServer,
                            remotePath = remotePath.ifBlank { "/" },
                            localPath = localPath.trim()
                        )
                    )
                },
                enabled = selectedServer > 0L && localPath.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(10)
        if (progress.isNotBlank()) {
            Text(progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (pairs.isEmpty()) {
            EmptyState(
                title = tr("No sync pairs yet", "هنوز جفت همگامی نیست"),
                subtitle = tr("Create one above to keep a phone folder in sync with the server", "برای همگام نگه داشتن یک پوشه گوشی با سرور، بالا یکی بسازید")
            )
        }
        pairs.forEach { pair ->
            val server = servers.firstOrNull { it.id == pair.serverId }
            SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(server?.name?.ifBlank { server.host } ?: tr("Server", "سرور"), style = MaterialTheme.typography.titleSmall)
                        Text("${pair.remotePath}  ⇄  ${pair.localPath}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { save(pairs.filter { it.id != pair.id }) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
                if (pair.lastSyncAt > 0L) ToolLine(tr("Last sync", "آخرین همگام‌سازی"), Format.date(pair.lastSyncAt))
                if (pair.lastResult.isNotBlank()) {
                    Text(pair.lastResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ToolGap(6)
                SoftButton(
                    text = if (busyId == pair.id) tr("Syncing...", "در حال همگام‌سازی...") else tr("Sync now", "همگام‌سازی الان"),
                    onClick = { sync(pair) },
                    enabled = busyId.isBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun AutoUploadScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var configs by remember { mutableStateOf(ToolSettings.autoUploads(context)) }
    var selectedServer by remember { mutableStateOf(servers.firstOrNull()?.id ?: -1L) }
    var remoteDir by remember { mutableStateOf("/uploads") }
    var localDir by remember { mutableStateOf(ToolSettings.defaultAutoUploadDir(context)) }
    var busyId by remember { mutableStateOf("") }

    fun save(next: List<AutoUploadConfig>) {
        ToolSettings.saveAutoUploads(context, next)
        configs = ToolSettings.autoUploads(context)
    }

    fun run(config: AutoUploadConfig) {
        if (busyId.isNotBlank()) return
        val server = servers.firstOrNull { it.id == config.serverId } ?: return
        busyId = config.id
        scope.launch {
            val pair = withContext(Dispatchers.IO) {
                runCatching { BackupManager.autoUpload(context, server, config) }.getOrNull()
            }
            busyId = ""
            if (pair != null) {
                save(ToolSettings.autoUploads(context).map { if (it.id == config.id) pair.first else it })
            } else {
                save(ToolSettings.autoUploads(context).map {
                    if (it.id == config.id) it.copy(lastRunAt = System.currentTimeMillis(), lastResult = tr("Upload failed", "آپلود ناموفق بود")) else it
                })
            }
        }
    }

    ToolsPage(
        title = tr("Auto-upload folder", "آپلود خودکار پوشه"),
        onBack = onBack,
        subtitle = tr("New files in the phone folder are uploaded automatically (checked every 15 minutes)", "فایل‌های جدید پوشه گوشی خودکار آپلود می‌شوند (هر ۱۵ دقیقه بررسی می‌شود)")
    ) {
        SectionCard {
            Text(tr("Watch a folder", "پایش یک پوشه"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            ServerChips(servers = servers, selectedId = selectedServer, onSelect = { selectedServer = it })
            ToolGap(8)
            AppTextField(value = remoteDir, onValueChange = { remoteDir = it }, label = tr("Destination folder on the server", "پوشه مقصد روی سرور"))
            ToolGap(8)
            AppTextField(value = localDir, onValueChange = { localDir = it }, label = tr("Phone folder path", "مسیر پوشه گوشی"))
            ToolGap(10)
            GradientButton(
                text = tr("Enable auto-upload", "فعال‌سازی آپلود خودکار"),
                onClick = {
                    save(
                        configs + AutoUploadConfig(
                            id = UUID.randomUUID().toString(),
                            serverId = selectedServer,
                            remoteDir = remoteDir.ifBlank { "/" },
                            localDir = localDir.trim()
                        )
                    )
                },
                enabled = selectedServer > 0L && localDir.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(10)
        if (configs.isEmpty()) {
            EmptyState(
                title = tr("No auto-upload folders", "هیچ پوشه آپلود خودکاری نیست"),
                subtitle = tr("Pick a folder to upload its new files automatically", "یک پوشه انتخاب کنید تا فایل‌های جدیدش خودکار آپلود شود")
            )
        }
        configs.forEach { cfg ->
            val server = servers.firstOrNull { it.id == cfg.serverId }
            SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(server?.name?.ifBlank { server.host } ?: tr("Server", "سرور"), style = MaterialTheme.typography.titleSmall)
                        Text("${cfg.localDir}  →  ${cfg.remoteDir}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { save(configs.filter { it.id != cfg.id }) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
                SwitchRow(
                    title = tr("Enabled", "فعال"),
                    checked = cfg.enabled,
                    onCheckedChange = { on -> save(configs.map { if (it.id == cfg.id) it.copy(enabled = on) else it }) }
                )
                if (cfg.lastRunAt > 0L) ToolLine(tr("Last run", "آخرین اجرا"), Format.date(cfg.lastRunAt))
                if (cfg.lastResult.isNotBlank()) {
                    Text(cfg.lastResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ToolGap(6)
                SoftButton(
                    text = if (busyId == cfg.id) tr("Uploading...", "در حال آپلود...") else tr("Run now", "اجرای الان"),
                    onClick = { run(cfg) },
                    enabled = busyId.isBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun FxpScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    var sourceServer by remember { mutableStateOf(servers.firstOrNull()?.id ?: -1L) }
    var destServer by remember { mutableStateOf(servers.getOrNull(1)?.id ?: servers.firstOrNull()?.id ?: -1L) }
    var sourcePath by remember { mutableStateOf("/") }
    var destPath by remember { mutableStateOf("/") }
    var pickedFile by remember { mutableStateOf<ir.driveb.app.model.RemoteFile?>(null) }
    var sourceListing by remember { mutableStateOf<List<ir.driveb.app.model.RemoteFile>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }

    fun loadSourceRoot() {
        if (busy) return
        val server = servers.firstOrNull { it.id == sourceServer } ?: return
        busy = true
        progress = tr("Reading source folder...", "در حال خواندن پوشه مبدأ...")
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    val client = ir.driveb.app.data.remote.ConnectionManager.openDedicated(server)
                    try {
                        client.list(sourcePath.ifBlank { "/" })
                    } finally {
                        runCatching { client.disconnect() }
                    }
                }.getOrNull()
            }
            progress = ""
            busy = false
            if (items == null) result = tr("Could not list the source folder", "خواندن پوشه مبدأ ممکن نشد")
            pickedFile = null
            sourceListing = items.orEmpty()
        }
    }

    ToolsPage(
        title = tr("Server to server transfer", "انتقال سرور به سرور"),
        onBack = onBack,
        subtitle = tr("Streams a file directly from the source server to the destination server", "فایل را مستقیم از سرور مبدأ به سرور مقصد جریان می‌دهد")
    ) {
        SectionCard {
            Text(tr("Source server", "سرور مبدأ"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            ServerChips(servers = servers, selectedId = sourceServer, onSelect = { sourceServer = it; sourceListing = emptyList(); pickedFile = null })
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(value = sourcePath, onValueChange = { sourcePath = it }, label = tr("Source folder", "پوشه مبدأ"), modifier = Modifier.weight(1f))
                SoftButton(text = tr("Open", "باز کردن"), onClick = { loadSourceRoot() }, enabled = sourceServer > 0L && !busy, height = 48)
            }
            if (sourceListing.isNotEmpty()) {
                ToolGap(6)
                Text(tr("Pick a file:", "یک فایل انتخاب کنید:"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                sourceListing.filter { !it.isDirectory }.take(100).forEach { f ->
                    val selected = pickedFile?.path == f.path
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { pickedFile = f }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            (if (selected) "◉ " else "○ ") + f.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "  " + Format.size(f.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        ToolGap(10)
        SectionCard {
            Text(tr("Destination server", "سرور مقصد"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            ServerChips(servers = servers, selectedId = destServer, onSelect = { destServer = it })
            ToolGap(8)
            AppTextField(value = destPath, onValueChange = { destPath = it }, label = tr("Destination folder on the second server", "پوشه مقصد روی سرور دوم"))
            ToolGap(10)
            GradientButton(
                text = if (busy) tr("Transferring...", "در حال انتقال...") else tr("Copy to destination", "کپی به مقصد"),
                onClick = {
                    val file = pickedFile ?: return@GradientButton
                    val src = servers.firstOrNull { it.id == sourceServer } ?: return@GradientButton
                    val dst = servers.firstOrNull { it.id == destServer } ?: return@GradientButton
                    busy = true
                    result = null
                    progress = tr("Starting...", "در حال شروع...")
                    scope.launch {
                        val destFile = ir.driveb.app.data.remote.RemotePaths.join(destPath.ifBlank { "/" }, file.name)
                        val outcome = withContext(Dispatchers.IO) {
                            runCatching {
                                BackupManager.serverToServer(src, file.path, dst, destFile, file.size) { p -> progress = p }
                                tr("Copied to $destFile", "به $destFile کپی شد")
                            }.getOrElse { it.message ?: tr("Transfer failed", "انتقال ناموفق بود") }
                        }
                        progress = ""
                        busy = false
                        result = outcome
                    }
                },
                enabled = pickedFile != null && sourceServer != destServer && !busy,
                modifier = Modifier.fillMaxWidth()
            )
            if (progress.isNotBlank()) {
                ToolGap(8)
                Text(progress, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            result?.let {
                ToolGap(8)
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
