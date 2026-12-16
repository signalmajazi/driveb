package ir.driveb.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.driveb.app.App
import ir.driveb.app.BuildConfig
import ir.driveb.app.data.AppSettings
import ir.driveb.app.data.PinHasher
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.model.ExportBundle
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SwitchRow
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.ui.theme.AccentPalettes
import ir.driveb.app.util.Format
import ir.driveb.app.util.LocalStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val app = remember { context.applicationContext as App }
    val scope = rememberCoroutineScope()
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val servers by app.serverRepository.servers.collectAsStateWithLifecycle(initialValue = emptyList())
    val connections by ConnectionManager.stats.collectAsStateWithLifecycle(initialValue = emptyMap())

    // Keep the exact same authenticator set as the lock screen prompt.
    val biometricAvailable = BiometricManager.from(context).canAuthenticate(
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
    ) == BiometricManager.BIOMETRIC_SUCCESS

    var pinDialog by remember { mutableStateOf(false) }
    var showVault by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showSupport by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    fun update(transform: (AppSettings) -> AppSettings) {
        scope.launch {
            try {
                app.settingsRepository.update(transform)
            } catch (e: Exception) {
                // Settings write failures must not crash the app.
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val servers = app.serverRepository.exportAll()
                        val text = json.encodeToString(ExportBundle.serializer(), ExportBundle(servers = servers))
                        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                            ?: error("cannot open file")
                    }.isSuccess
                }
                message = if (ok) "پشتیبان سرورها ذخیره شد" else "ذخیره پشتیبان ناموفق بود"
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("cannot open file")
                        val bundle = json.decodeFromString(ExportBundle.serializer(), text)
                        app.serverRepository.importAll(bundle.servers)
                        bundle.servers.size
                    }.getOrNull()
                }
                message = if (imported != null) "$imported سرور بازیابی شد" else "خواندن فایل پشتیبان ناموفق بود"
            }
        }
    }

    if (showVault) {
        BackHandler { showVault = false }
        VaultScreen(onBack = { showVault = false })
        return
    }
    if (showPrivacy) {
        BackHandler { showPrivacy = false }
        PrivacyScreen(onBack = { showPrivacy = false })
        return
    }
    if (showAbout) {
        BackHandler { showAbout = false }
        AboutScreen(onBack = { showAbout = false })
        return
    }
    if (showSupport) {
        BackHandler { showSupport = false }
        SupportScreen(
            onBack = { showSupport = false },
            onEmail = { openSupportEmail(context) }
        )
        return
    }

    val downloadDir = remember { LocalStorage.downloadDir(context) }
    var usedBytes by remember { mutableStateOf(0L) }
    var savedFiles by remember { mutableStateOf(0) }
    // Scan the download folder off the main thread; a large folder must not freeze the UI.
    LaunchedEffect(downloadDir) {
        val stats = withContext(Dispatchers.IO) {
            runCatching {
                var bytes = 0L
                var count = 0
                downloadDir.walkTopDown().forEach { file ->
                    if (file.isFile) {
                        bytes += file.length()
                        count++
                    }
                }
                bytes to count
            }.getOrDefault(0L to 0)
        }
        usedBytes = stats.first
        savedFiles = stats.second
    }

    // A connected server that reports filesystem capacity is shown at the top of the
    // storage card; when none is connected the internal app storage is shown instead.
    val storageConnection = connections.values.firstOrNull {
        it.info.storageTotal != null && it.info.storageFree != null && it.info.storageTotal > 0L
    }
    val storageServerName = storageConnection?.let { conn ->
        servers.firstOrNull { it.id == conn.serverId }?.let { it.name.ifBlank { it.host } } ?: "سرور متصل"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
            .padding(top = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIconBox(icon = Icons.Rounded.Settings, size = 40, iconSize = 22)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("تنظیمات", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "ظاهر، امنیت، انتقال و پشتیبان‌گیری",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val banner = message
            if (banner != null) {
                SectionCard(padding = 10) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = banner,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { message = null }) { Text("باشه") }
                    }
                }
            }

            // ---------- Storage: connected server first, internal storage as fallback ----------
            SectionCard(padding = 13) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TintedIconBox(icon = Icons.Rounded.Storage, size = 34, iconSize = 18)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (storageConnection != null) "حافظه سرور" else "حافظه داخلی برنامه",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (storageConnection != null) {
                                "${storageServerName} • ${Format.size(storageConnection.info.storageTotal ?: 0L)}"
                            } else {
                                downloadDir.absolutePath.removePrefix("/storage/emulated/0/")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (storageConnection != null) {
                        Surface(
                            onClick = { ConnectionManager.refreshStats(storageConnection.serverId) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "به‌روزرسانی حافظه", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (storageConnection != null) {
                    val total = storageConnection.info.storageTotal ?: 0L
                    val free = storageConnection.info.storageFree ?: 0L
                    val used = (total - free).coerceAtLeast(0L)
                    val ratio = if (total > 0L) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                    Spacer(Modifier.height(6.dp))
                    CompactValueRow("استفاده‌شده", Format.size(used))
                    CompactValueRow("باقی‌مانده", Format.size(free))
                    CompactValueRow("کل فضای سرور", Format.size(total))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "حافظه داخلی برنامه: ${Format.size(usedBytes)} • $savedFiles فایل",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                    CompactValueRow("حجم فایل‌های ذخیره‌شده", Format.size(usedBytes))
                    CompactValueRow("تعداد فایل", "$savedFiles مورد")
                    Text(
                        "برای نمایش حافظه سرور، ابتدا به یک سرور متصل شوید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactButton(
                        text = "پاک‌سازی موقت",
                        icon = Icons.Rounded.DeleteSweep,
                        onClick = {
                            scope.launch {
                                val freed = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val dir = LocalStorage.tempDir(context)
                                        var sum = 0L
                                        dir.walkBottomUp().forEach { f ->
                                            if (f != dir && f.isFile) {
                                                sum += f.length()
                                                f.delete()
                                            }
                                        }
                                        sum
                                    }.getOrDefault(0L)
                                }
                                message = "حافظه موقت پاک شد (${Format.size(freed)} آزاد شد)"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    CompactButton(
                        text = "پاک‌کردن مسیرهای اخیر",
                        icon = Icons.Rounded.DeleteSweep,
                        onClick = {
                            scope.launch {
                                try {
                                    app.settingsRepository.clearLastPaths()
                                } catch (e: Exception) {
                                    // Ignore storage failures.
                                }
                                message = "مسیرهای ذخیره‌شده پاک شد"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ---------- Appearance ----------
            SectionCard(padding = 13) {
                SectionTitle("ظاهر برنامه")
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("system" to "سیستم", "light" to "روشن", "dark" to "تیره").forEach { (value, label) ->
                        SmallChip(
                            text = label,
                            selected = settings.theme == value,
                            onClick = { update { it.copy(theme = value) } },
                            icon = if (value == "dark") Icons.Rounded.DarkMode else null
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AccentPalettes.forEach { palette ->
                        SmallChip(
                            text = palette.label,
                            selected = settings.accent == palette.key,
                            onClick = { update { it.copy(accent = palette.key) } },
                            dotColor = palette.primary
                        )
                    }
                }
            }

            // ---------- Security ----------
            SectionCard(padding = 13) {
                SectionTitle("قفل و امنیت")
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    title = "قفل برنامه",
                    subtitle = if (settings.lockEnabled && settings.pinHash.isNotBlank())
                        "ورود با رمز ۴ رقمی یا اثر انگشت"
                    else "رمز ۴ رقمی هنگام باز کردن برنامه",
                    checked = settings.lockEnabled && settings.pinHash.isNotBlank(),
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            pinDialog = true
                        } else {
                            update { it.copy(lockEnabled = false, pinHash = "", biometricEnabled = false) }
                        }
                    }
                )
                if (settings.lockEnabled && settings.pinHash.isNotBlank()) {
                    SwitchRow(
                        title = "ورود با اثر انگشت",
                        subtitle = if (biometricAvailable) "ورود با اثر انگشت یا چهره دستگاه"
                        else "این دستگاه حسگر اثر انگشت فعال ندارد",
                        checked = settings.biometricEnabled && biometricAvailable,
                        enabled = biometricAvailable,
                        onCheckedChange = { enabled -> update { it.copy(biometricEnabled = enabled) } }
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "زمان قفل خودکار",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0 to "فوری", 1 to "۱ دقیقه", 5 to "۵ دقیقه", 15 to "۱۵ دقیقه").forEach { (minutes, label) ->
                            SmallChip(
                                text = label,
                                selected = settings.autoLockMinutes == minutes,
                                onClick = { update { it.copy(autoLockMinutes = minutes) } }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    CompactButton(
                        text = "تغییر رمز ۴ رقمی",
                        icon = Icons.Rounded.Password,
                        onClick = { pinDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // ---------- File browser ----------
            SectionCard(padding = 13) {
                SectionTitle("مرورگر فایل")
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    title = "نمایش فایل‌های مخفی",
                    subtitle = "فایل‌هایی که با نقطه شروع می‌شوند (مثل .htaccess)",
                    checked = settings.showHidden,
                    onCheckedChange = { enabled -> update { it.copy(showHidden = enabled) } }
                )
                SwitchRow(
                    title = "تأیید قبل از حذف",
                    subtitle = "پیش از حذف فایل‌ها پنجره تأیید نمایش داده شود",
                    checked = settings.confirmDelete,
                    onCheckedChange = { enabled -> update { it.copy(confirmDelete = enabled) } }
                )
                SwitchRow(
                    title = "یادآوری آخرین پوشه هر سرور",
                    subtitle = "هنگام اتصال، آخرین پوشه باز شده نمایش داده شود",
                    checked = settings.rememberLastPath,
                    onCheckedChange = { enabled ->
                        update { it.copy(rememberLastPath = enabled) }
                        if (!enabled) scope.launch { app.settingsRepository.clearLastPaths() }
                    }
                )
            }

            // ---------- Transfers ----------
            SectionCard(padding = 13) {
                SectionTitle("انتقال فایل")
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    title = "فقط با Wi-Fi",
                    subtitle = "انتقال فقط روی Wi-Fi یا شبکه بدون مصرف داده",
                    checked = settings.wifiOnly,
                    onCheckedChange = { enabled -> update { it.copy(wifiOnly = enabled) } }
                )
                SwitchRow(
                    title = "اعلان پایان انتقال",
                    subtitle = "اعلان هنگام کامل شدن آپلود یا دانلود",
                    checked = settings.notifyOnComplete,
                    onCheckedChange = { enabled -> update { it.copy(notifyOnComplete = enabled) } }
                )
                SwitchRow(
                    title = "روشن ماندن صفحه هنگام انتقال",
                    subtitle = "صفحه در حین آپلود یا دانلود خاموش نشود",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { enabled -> update { it.copy(keepScreenOn = enabled) } }
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "انتقال‌های هم‌زمان (آپلود/دانلود موازی)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(1 to "۱", 2 to "۲", 3 to "۳", 4 to "۴", 6 to "۶", 8 to "۸").forEach { (count, label) ->
                        SmallChip(
                            text = "$label فایل",
                            selected = settings.maxParallel == count,
                            onClick = { update { it.copy(maxParallel = count) } },
                            icon = Icons.Rounded.SwapVert
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "محدودیت سرعت آپلود و دانلود",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        0 to "بدون محدودیت",
                        1024 to "۱ MB/s",
                        2048 to "۲ MB/s",
                        5120 to "۵ MB/s"
                    ).forEach { (kbps, label) ->
                        SmallChip(
                            text = label,
                            selected = settings.speedLimitKbps == kbps,
                            onClick = { update { it.copy(speedLimitKbps = kbps) } }
                        )
                    }
                }
            }

            // ---------- Backup, vault, about ----------
            SectionCard(padding = 13) {
                SectionTitle("پشتیبان‌گیری، گاوصندوق و درباره")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactButton(
                        text = "خروجی سرورها",
                        icon = Icons.Rounded.Backup,
                        onClick = { exportLauncher.launch("driveb-servers.json") },
                        modifier = Modifier.weight(1f)
                    )
                    CompactButton(
                        text = "بازیابی",
                        icon = Icons.Rounded.Restore,
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactButton(
                        text = "گاوصندوق امن",
                        icon = Icons.Rounded.Lock,
                        onClick = { showVault = true },
                        modifier = Modifier.weight(1f)
                    )
                    CompactButton(
                        text = "حریم خصوصی",
                        icon = Icons.Rounded.PrivacyTip,
                        onClick = { showPrivacy = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactButton(
                        text = "درباره برنامه",
                        icon = Icons.Rounded.Info,
                        onClick = { showAbout = true },
                        modifier = Modifier.weight(1f)
                    )
                    CompactButton(
                        text = "پشتیبانی",
                        icon = Icons.Rounded.Email,
                        onClick = { openSupportEmail(context) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "DriveB ${BuildConfig.VERSION_NAME} • ساخته‌شده توسط تیم signalmajazi",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (pinDialog) {
        PinSetupDialog(
            hasExisting = settings.pinHash.isNotBlank(),
            onDismiss = { pinDialog = false },
            onConfirm = { pin ->
                // Saving or changing the PIN must not switch off fingerprint unlock.
                // The first time the app lock is set up, fingerprint unlock is enabled
                // automatically when the device supports it.
                update { current ->
                    val enablingLock = !current.lockEnabled || current.pinHash.isBlank()
                    current.copy(
                        lockEnabled = true,
                        pinHash = PinHasher.hash(pin),
                        biometricEnabled = if (enablingLock && biometricAvailable) {
                            true
                        } else {
                            current.biometricEnabled
                        }
                    )
                }
                pinDialog = false
                message = "رمز ۴ رقمی ذخیره شد"
            }
        )
    }
}

@Composable
private fun CompactValueRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
    }
}

/** Small pill-shaped selectable chip used throughout the compact settings screen. */
@Composable
private fun SmallChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    dotColor: Color? = null
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(dotColor, RoundedCornerShape(50))
                )
            }
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
private fun CompactButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(40.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun openSupportEmail(context: android.content.Context) {
    val address = "mihanp20@gmail.com"
    val subject = "پشتیبانی DriveB — نسخه ${BuildConfig.VERSION_NAME}"
    val mailTo = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$address")).apply {
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, "سلام،\n\n")
    }
    val opened = runCatching { context.startActivity(mailTo) }.isSuccess
    if (!opened) {
        val fallback = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
            putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        val chooser = runCatching { context.startActivity(Intent.createChooser(fallback, "ارسال ایمیل به پشتیبانی")) }.isSuccess
        if (!chooser) {
            Toast.makeText(context, "برنامه ایمیل روی دستگاه پیدا نشد. آدرس: $address", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
private fun PinSetupDialog(
    hasExisting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val valid = first.length == 4 && second.length == 4 && first == second
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasExisting) "تغییر رمز ۴ رقمی" else "تعیین رمز ۴ رقمی") },
        text = {
            Column {
                AppTextField(
                    value = first,
                    onValueChange = { value -> first = value.filter { it.isDigit() }.take(4) },
                    label = "رمز جدید",
                    isPassword = true,
                    keyboardType = KeyboardType.NumberPassword
                )
                Spacer(Modifier.height(10.dp))
                AppTextField(
                    value = second,
                    onValueChange = { value -> second = value.filter { it.isDigit() }.take(4) },
                    label = "تکرار رمز",
                    isPassword = true,
                    keyboardType = KeyboardType.NumberPassword
                )
                if (second.length == 4 && first != second) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "رمزها یکسان نیستند",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(first) }, enabled = valid) { Text("ذخیره") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}
