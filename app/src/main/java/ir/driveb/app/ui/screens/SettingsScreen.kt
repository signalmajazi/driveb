package ir.driveb.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.driveb.app.App
import ir.driveb.app.BuildConfig
import ir.driveb.app.data.AppSettings
import ir.driveb.app.data.PinHasher
import ir.driveb.app.model.ExportBundle
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.InfoRow
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.ui.theme.AccentPalettes
import ir.driveb.app.util.LocalStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val app = remember { context.applicationContext as App }
    val scope = rememberCoroutineScope()
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())

    val biometricAvailable = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    var pinDialog by remember { mutableStateOf(false) }
    var showVault by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showSupport by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    fun update(transform: (AppSettings) -> AppSettings) {
        scope.launch { app.settingsRepository.update(transform) }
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
    val usedBytes = remember(downloadDir) {
        downloadDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIconBox(icon = Icons.Rounded.Settings, size = 48, iconSize = 26)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("تنظیمات", style = MaterialTheme.typography.titleLarge)
                Text(
                    "ظاهر، امنیت و پشتیبان‌گیری",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        val banner = message
        if (banner != null) {
            SectionCard(padding = 12) {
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

        SectionCard {
            SectionTitle("ظاهر برنامه")
            Spacer(Modifier.height(10.dp))
            Text(
                "تم رنگی",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "سیستم", "light" to "روشن", "dark" to "تیره").forEach { (value, label) ->
                    FilterChip(
                        selected = settings.theme == value,
                        onClick = { update { it.copy(theme = value) } },
                        label = { Text(label) },
                        leadingIcon = if (value == "dark") {
                            { Icon(Icons.Rounded.DarkMode, contentDescription = null) }
                        } else null
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "رنگ اصلی",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentPalettes.forEach { palette ->
                    FilterChip(
                        selected = settings.accent == palette.key,
                        onClick = { update { it.copy(accent = palette.key) } },
                        label = { Text(palette.label) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .background(palette.primary, RoundedCornerShape(50))
                            )
                        }
                    )
                }
            }
        }

        SectionCard {
            SectionTitle("قفل و امنیت")
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "قفل برنامه",
                subtitle = if (settings.lockEnabled && settings.pinHash.isNotBlank())
                    "برای ورود، رمز ۴ رقمی یا اثر انگشت لازم است"
                else "هنگام باز کردن برنامه رمز ۴ رقمی خواسته شود",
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
                    subtitle = if (biometricAvailable) "استفاده از حسگر اثر انگشت یا قفل صفحه گوشی"
                    else "این دستگاه حسگر اثر انگشت فعال ندارد",
                    checked = settings.biometricEnabled && biometricAvailable,
                    enabled = biometricAvailable,
                    onCheckedChange = { enabled -> update { it.copy(biometricEnabled = enabled) } }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("زمان قفل خودکار", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "قفل شدن برنامه بعد از خروج از آن",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "فوری", 1 to "۱ دقیقه", 5 to "۵ دقیقه", 15 to "۱۵ دقیقه").forEach { (minutes, label) ->
                        FilterChip(
                            selected = settings.autoLockMinutes == minutes,
                            onClick = { update { it.copy(autoLockMinutes = minutes) } },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                SoftButton(
                    text = "تغییر رمز ۴ رقمی",
                    onClick = { pinDialog = true },
                    icon = Icons.Rounded.Password
                )
            }
        }

        SectionCard {
            SectionTitle("مرورگر فایل")
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "نمایش فایل‌های مخفی",
                subtitle = "فایل‌ها و پوشه‌هایی که با نقطه شروع می‌شوند (مثل .htaccess)",
                checked = settings.showHidden,
                onCheckedChange = { enabled -> update { it.copy(showHidden = enabled) } }
            )
        }

        SectionCard {
            SectionTitle("انتقال فایل")
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "فقط با Wi-Fi",
                subtitle = "انتقال فایل‌ها فقط وقتی به Wi-Fi یا شبکه بدون مصرف داده وصل هستید انجام شود",
                checked = settings.wifiOnly,
                onCheckedChange = { enabled -> update { it.copy(wifiOnly = enabled) } }
            )
            SwitchRow(
                title = "اعلان پایان انتقال",
                subtitle = "نمایش اعلان هنگام کامل شدن آپلود یا دانلود",
                checked = settings.notifyOnComplete,
                onCheckedChange = { enabled -> update { it.copy(notifyOnComplete = enabled) } }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "محدود کردن سرعت آپلود و دانلود برای جلوگیری از مصرف زیاد اینترنت",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    0 to "بدون محدودیت",
                    1024 to "۱ مگابایت بر ثانیه",
                    2048 to "۲ مگابایت بر ثانیه",
                    5120 to "۵ مگابایت بر ثانیه"
                ).forEach { (kbps, label) ->
                    FilterChip(
                        selected = settings.speedLimitKbps == kbps,
                        onClick = { update { it.copy(speedLimitKbps = kbps) } },
                        label = { Text(label) }
                    )
                }
            }
        }

        SectionCard {
            SectionTitle("پشتیبان‌گیری از سرورها")
            Spacer(Modifier.height(8.dp))
            Text(
                "می‌توانید لیست سرورها را در یک فایل JSON ذخیره و بعداً بازیابی کنید. توجه: رمز سرورها در این فایل به‌صورت متن است، فایل را در جای امن نگه دارید.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftButton(
                    text = "خروجی پشتیبان",
                    onClick = { exportLauncher.launch("driveb-servers.json") },
                    icon = Icons.Rounded.Backup,
                    modifier = Modifier.weight(1f)
                )
                SoftButton(
                    text = "بازیابی",
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    icon = Icons.Rounded.Restore,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        SectionCard {
            SectionTitle("گاوصندوق امن")
            Spacer(Modifier.height(8.dp))
            Text(
                "فایل‌های مهم را با رمزنگاری AES-256-GCM و کلید داخل دستگاه در گاوصندوق نگه دارید.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            SoftButton(
                text = "باز کردن گاوصندوق",
                onClick = { showVault = true },
                icon = Icons.Rounded.Lock,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionCard {
            SectionTitle("حافظه و درباره")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TintedIconBox(icon = Icons.Rounded.Storage, size = 38, iconSize = 20)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("حافظه داخلی برنامه", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        downloadDir.absolutePath.removePrefix("/storage/emulated/0/"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            InfoRow("حجم فایل‌های ذخیره‌شده", ir.driveb.app.util.Format.size(usedBytes) + " • " + (downloadDir.listFiles()?.size ?: 0) + " مورد")
            InfoRow("نسخه برنامه", BuildConfig.VERSION_NAME)
            Spacer(Modifier.height(10.dp))
            SoftButton(
                text = "پاک‌سازی فایل‌های موقت",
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
                        message = "حافظه موقت پاک شد (${ir.driveb.app.util.Format.size(freed)} آزاد شد)"
                    }
                },
                icon = Icons.Rounded.DeleteSweep,
                modifier = Modifier.fillMaxWidth()
            )
        }

        SectionCard {
            SectionTitle("درباره، حریم خصوصی و پشتیبانی")
            Spacer(Modifier.height(8.dp))
            SoftButton(
                text = "سیاست حریم خصوصی",
                onClick = { showPrivacy = true },
                icon = Icons.Rounded.PrivacyTip,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            SoftButton(
                text = "درباره برنامه",
                onClick = { showAbout = true },
                icon = Icons.Rounded.Info,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            SoftButton(
                text = "پشتیبانی (ایمیل به mihanp20@gmail.com)",
                onClick = { openSupportEmail(context) },
                icon = Icons.Rounded.Email,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "ایمیل پشتیبانی: mihanp20@gmail.com",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "DriveB — مدیریت سرورهای FTP، FTPS، SFTP و WebDAV با مرورگر دوطرفه، انتقال‌های پس‌زمینه و قفل امن.",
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
                update {
                    it.copy(
                        lockEnabled = true,
                        pinHash = PinHasher.hash(pin),
                        biometricEnabled = it.biometricEnabled && biometricAvailable
                    )
                }
                pinDialog = false
                message = "رمز ۴ رقمی ذخیره شد"
            }
        )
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
