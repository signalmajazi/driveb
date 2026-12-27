package ir.driveb.app.tools

import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

// ---------------------------------------------------------------------------
// Global search
// ---------------------------------------------------------------------------

@Composable
fun GlobalSearchScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<GlobalSearchResult?>(null) }

    fun runSearch() {
        if (busy || query.isBlank()) return
        busy = true
        progress = ""
        result = null
        scope.launch {
            result = runCatching { GlobalSearch.search(app, query) { progress = it } }
                .getOrElse { GlobalSearchResult(errors = listOf(it.message ?: "Error")) }
            busy = false
        }
    }

    ToolsPage(
        title = tr("Global search", "جستجوی سراسری"),
        onBack = onBack,
        subtitle = tr("Search file names across all ${trNumber(servers.size)} saved servers", "جستجوی نام فایل در ${trNumber(servers.size)} سرور ذخیره‌شده")
    ) {
        SectionCard {
            AppTextField(
                value = query,
                onValueChange = { query = it },
                label = tr("File name contains...", "بخشی از نام فایل..."),
                leadingIcon = Icons.Rounded.Search
            )
            ToolGap(8)
            GradientButton(
                text = if (busy) tr("Searching...", "در حال جستجو...") else tr("Search all servers", "جستجو در همه سرورها"),
                onClick = { runSearch() },
                enabled = query.isNotBlank() && !busy,
                modifier = Modifier.fillMaxWidth()
            )
            if (busy && progress.isNotBlank()) {
                ToolGap(6)
                Text(
                    tr("Checking: $progress", "در حال بررسی: $progress"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        ToolGap(12)

        val r = result
        if (r != null) {
            if (r.hits.isEmpty()) {
                EmptyState(
                    title = tr("No matching files", "فایلی پیدا نشد"),
                    subtitle = tr("Try a shorter name or check the server connection", "نام کوتاه‌تری امتحان کنید یا اتصال سرور را بررسی کنید"),
                    icon = Icons.Rounded.Search
                )
            } else {
                Text(
                    tr("${trNumber(r.hits.size)} results", "${trNumber(r.hits.size)} نتیجه"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                r.hits.forEach { hit ->
                    SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hit.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${hit.serverName} • ${hit.path}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    if (hit.isDirectory) tr("Folder", "پوشه") else Format.size(hit.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { copyFromTools(context, hit.path, tr("Path copied", "مسیر کپی شد")) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Copy path", "کپی مسیر"))
                            }
                        }
                    }
                }
            }
            if (r.errors.isNotEmpty()) {
                ToolGap(4)
                Text(
                    tr("Some servers could not be searched:", "برخی سرورها قابل جستجو نبودند:"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutputBlock(r.errors.joinToString("\n"))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Text diff
// ---------------------------------------------------------------------------

@Composable
fun DiffScreen(onBack: () -> Unit) {
    var oldText by remember { mutableStateOf("") }
    var newText by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf<List<DiffLine>?>(null) }

    ToolsPage(
        title = tr("Compare texts", "مقایسه متن‌ها"),
        onBack = onBack,
        subtitle = tr("Line-by-line comparison of two texts (up to 1500 lines each)", "مقایسه خط‌به‌خط دو متن (حداکثر ۱۵۰۰ خط هر کدام)")
    ) {
        SectionCard {
            Text(tr("Original (old)", "متن اصلی (قدیمی)"), style = MaterialTheme.typography.titleSmall)
            ToolGap(6)
            AppTextField(
                value = oldText,
                onValueChange = { oldText = it },
                label = tr("Paste the old text", "متن قدیمی را بچسبانید"),
                singleLine = false,
                minLines = 5
            )
            ToolGap(10)
            Text(tr("New", "متن جدید"), style = MaterialTheme.typography.titleSmall)
            ToolGap(6)
            AppTextField(
                value = newText,
                onValueChange = { newText = it },
                label = tr("Paste the new text", "متن جدید را بچسبانید"),
                singleLine = false,
                minLines = 5
            )
            ToolGap(10)
            GradientButton(
                text = tr("Compare", "مقایسه"),
                icon = Icons.Rounded.Difference,
                onClick = { lines = DiffUtil.diff(oldText, newText) },
                enabled = oldText.isNotEmpty() || newText.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(12)

        val diff = lines
        if (diff != null) {
            val added = diff.count { it.kind == DiffKind.ADDED }
            val removed = diff.count { it.kind == DiffKind.REMOVED }
            Text(
                tr("+${trNumber(added)} added • -${trNumber(removed)} removed", "+${trNumber(added)} افزوده • -${trNumber(removed)} حذف‌شده"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            SectionCard(padding = 10) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    diff.take(600).forEach { line ->
                        val color = when (line.kind) {
                            DiffKind.ADDED -> Color(0xFF0E9F6E)
                            DiffKind.REMOVED -> Color(0xFFDC2626)
                            DiffKind.SAME -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val prefix = when (line.kind) {
                            DiffKind.ADDED -> "+"
                            DiffKind.REMOVED -> "-"
                            DiffKind.SAME -> " "
                        }
                        val number = if (line.newLine > 0) line.newLine else line.oldLine
                        Text(
                            text = "${number.toString().padStart(4)} $prefix ${line.text}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = color,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Encrypt / decrypt text
// ---------------------------------------------------------------------------

@Composable
fun CryptoScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var plain by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun encrypt() {
        if (password.isBlank() || plain.isBlank()) return
        busy = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching { Base64.encodeToString(FileCrypto.encryptBytes(plain.toByteArray(Charsets.UTF_8), password), Base64.NO_WRAP) }
            }
            result.onSuccess { output = it }.onFailure { error = it.message ?: tr("Encryption failed", "رمزگذاری ناموفق بود"); output = "" }
            busy = false
        }
    }

    fun decrypt() {
        if (password.isBlank() || plain.isBlank()) return
        busy = true
        error = null
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val bytes = Base64.decode(plain.filterNot { it.isWhitespace() }, Base64.NO_WRAP)
                    String(FileCrypto.decryptBytes(bytes, password), Charsets.UTF_8)
                }
            }
            result.onSuccess { output = it }.onFailure {
                error = tr("Wrong password or invalid encrypted text", "رمز اشتباه است یا متن رمزگذاری‌شده معتبر نیست")
                output = ""
            }
            busy = false
        }
    }

    ToolsPage(
        title = tr("Encrypt & decrypt", "رمزگذاری و رمزگشایی"),
        onBack = onBack,
        subtitle = tr("AES-256-GCM with PBKDF2 key derivation, fully offline", "AES-256-GCM با کلید PBKDF2، کاملاً آفلاین")
    ) {
        SectionCard {
            AppTextField(
                value = plain,
                onValueChange = { plain = it },
                label = tr("Text (or encrypted Base64 text)", "متن (یا متن رمزگذاری‌شده Base64)"),
                singleLine = false,
                minLines = 5
            )
            ToolGap(8)
            AppTextField(
                value = password,
                onValueChange = { password = it },
                label = tr("Password", "رمز"),
                isPassword = true
            )
            ToolGap(10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(
                    text = tr("Encrypt", "رمزگذاری"),
                    onClick = { encrypt() },
                    enabled = plain.isNotBlank() && password.isNotBlank() && !busy,
                    modifier = Modifier.weight(1f)
                )
                SoftButton(
                    text = tr("Decrypt", "رمزگشایی"),
                    onClick = { decrypt() },
                    enabled = plain.isNotBlank() && password.isNotBlank() && !busy,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        ToolGap(12)

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            ToolGap(8)
        }
        if (output.isNotEmpty()) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("Result", "نتیجه"),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { copyFromTools(context, output, tr("Copied", "کپی شد")) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Copy", "کپی"))
                    }
                }
                OutputBlock(output)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// QR code
// ---------------------------------------------------------------------------

@Composable
fun QrScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    // The generated text is saveable, and the bitmap is derived from it, so the QR
    // survives locking the app or switching tabs instead of disappearing.
    var generated by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val bitmap = remember(generated) {
        if (generated.isBlank()) null else QrGenerator.generate(generated, 720)
    }

    fun generate() {
        val value = text.trim()
        val bmp = QrGenerator.generate(value, 720)
        generated = if (bmp != null) value else ""
        error = if (bmp == null) tr("Could not create the QR code", "ساخت کد QR ممکن نشد") else null
    }

    fun saveAndShare(bmp: Bitmap) {
        runCatching {
            val file = File(ToolSettings.exportDir(context), "qr-${System.currentTimeMillis()}.png")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            shareFileFromTools(context, file, "image/png")
        }
    }

    ToolsPage(
        title = tr("QR code", "کد QR"),
        onBack = onBack,
        subtitle = tr("Create a QR code for any link or text", "ساخت کد QR برای هر لینک یا متن")
    ) {
        SectionCard {
            AppTextField(
                value = text,
                onValueChange = { text = it },
                label = tr("Link or text", "لینک یا متن"),
                leadingIcon = Icons.Rounded.QrCode2,
                singleLine = false,
                minLines = 2
            )
            ToolGap(10)
            GradientButton(
                text = tr("Create QR code", "ساخت کد QR"),
                onClick = { generate() },
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(12)
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        val bmp = bitmap
        if (bmp != null) {
            SectionCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = tr("QR code", "کد QR"),
                        modifier = Modifier.size(260.dp)
                    )
                }
                ToolGap(10)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(
                        text = tr("Share / save", "اشتراک / ذخیره"),
                        icon = Icons.Rounded.Share,
                        onClick = { saveAndShare(bmp) },
                        modifier = Modifier.weight(1f)
                    )
                    SoftButton(
                        text = tr("Copy text", "کپی متن"),
                        icon = Icons.Rounded.ContentCopy,
                        onClick = { copyFromTools(context, text, tr("Copied", "کپی شد")) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// TOTP authenticator
// ---------------------------------------------------------------------------

@Composable
fun TotpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(ToolSettings.totpEntries(context)) }
    var input by remember { mutableStateOf("") }
    var issuer by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }

    fun reload() { entries = ToolSettings.totpEntries(context) }

    fun add() {
        val raw = input.trim()
        if (raw.isBlank()) return
        val parsed = Totp.parseOtpAuth(raw)
        val secret = parsed?.third ?: raw
        if (!Totp.isValidSecret(secret)) {
            error = tr("Invalid Base32 secret or otpauth link", "کد Base32 یا لینک otpauth معتبر نیست")
            return
        }
        error = null
        val entry = TotpEntry(
            id = UUID.randomUUID().toString(),
            issuer = (parsed?.first ?: issuer).trim(),
            account = (parsed?.second ?: account).trim(),
            secretEnc = ToolSettings.encryptSecret(secret),
            addedAt = System.currentTimeMillis()
        )
        ToolSettings.saveTotpEntries(context, entries + entry)
        input = ""
        issuer = ""
        account = ""
        reload()
    }

    ToolsPage(
        title = tr("Authenticator (TOTP)", "کد تأیید دوعاملی (TOTP)"),
        onBack = onBack,
        subtitle = tr("Codes are stored encrypted on this device only", "کدها فقط به‌صورت رمزنگاری‌شده روی همین دستگاه ذخیره می‌شوند")
    ) {
        SectionCard {
            AppTextField(
                value = input,
                onValueChange = { input = it },
                label = tr("Secret (Base32) or otpauth:// link", "کد مخفی (Base32) یا لینک otpauth://"),
                singleLine = false,
                minLines = 2
            )
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(
                    value = issuer,
                    onValueChange = { issuer = it },
                    label = tr("Issuer (optional)", "سرویس (اختیاری)"),
                    modifier = Modifier.weight(1f)
                )
                AppTextField(
                    value = account,
                    onValueChange = { account = it },
                    label = tr("Account (optional)", "حساب (اختیاری)"),
                    modifier = Modifier.weight(1f)
                )
            }
            error?.let {
                ToolGap(6)
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            ToolGap(10)
            GradientButton(
                text = tr("Add account", "افزودن حساب"),
                onClick = { add() },
                enabled = input.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(12)

        if (entries.isEmpty()) {
            EmptyState(
                title = tr("No accounts yet", "هنوز حسابی اضافه نشده"),
                subtitle = tr("Add the secret or otpauth link of your two-factor account", "کد مخفی یا لینک otpauth حساب دوعاملی خود را اضافه کنید"),
                icon = Icons.Rounded.QrCode2
            )
        }
        entries.forEach { entry ->
            val secret = runCatching { ToolSettings.decryptSecret(entry.secretEnc) }.getOrNull().orEmpty()
            val code = Totp.code(secret, now) ?: "------"
            val left = Totp.secondsLeft(now)
            SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            listOf(entry.issuer, entry.account).filter { it.isNotBlank() }.joinToString(" • ")
                                .ifBlank { tr("Account", "حساب") },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            code.chunked(3).joinToString(" "),
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            tr("Valid for ${trNumber(left)}s", "اعتبار: ${trNumber(left)} ثانیه"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { copyFromTools(context, code, tr("Code copied", "کد کپی شد")) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Copy code", "کپی کد"))
                    }
                    IconButton(onClick = {
                        ToolSettings.saveTotpEntries(context, entries.filterNot { it.id == entry.id })
                        reload()
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (entries.isNotEmpty()) {
            ToolGap(4)
            Text(
                tr("Tip: codes refresh every 30 seconds.", "نکته: کدها هر ۳۰ ثانیه تازه می‌شوند."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Profiles
// ---------------------------------------------------------------------------

@Composable
fun ProfilesScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    var profiles by remember { mutableStateOf(ToolSettings.profiles(context)) }
    var activeId by remember { mutableStateOf(ToolSettings.activeProfileId(context)) }
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<Long>()) }

    fun reload() {
        profiles = ToolSettings.profiles(context)
        activeId = ToolSettings.activeProfileId(context)
    }

    ToolsPage(
        title = tr("Profiles", "پروفایل‌ها"),
        onBack = onBack,
        subtitle = tr("Group servers into work / personal sets and switch between them", "دسته‌بندی سرورها در پروفایل‌های کاری و شخصی و جابه‌جایی بین آن‌ها")
    ) {
        SectionCard {
            AppTextField(
                value = name,
                onValueChange = { name = it },
                label = tr("Profile name (e.g. Work)", "نام پروفایل (مثلاً کاری)")
            )
            ToolGap(8)
            Text(
                tr("Servers in this profile", "سرورهای این پروفایل"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ToolGap(4)
            if (servers.isEmpty()) {
                Text(
                    tr("No servers saved yet", "هنوز سروری ذخیره نشده"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    servers.forEach { server ->
                        FilterChip(
                            selected = server.id in selected,
                            onClick = {
                                selected = if (server.id in selected) selected - server.id else selected + server.id
                            },
                            label = { Text(server.name.ifBlank { server.host }, maxLines = 1) }
                        )
                    }
                }
            }
            ToolGap(10)
            GradientButton(
                text = tr("Create profile", "ساخت پروفایل"),
                onClick = {
                    if (name.isBlank()) return@GradientButton
                    val profile = Profile(UUID.randomUUID().toString(), name.trim(), selected.toList())
                    ToolSettings.saveProfiles(context, profiles + profile)
                    name = ""
                    selected = emptySet()
                    if (activeId.isBlank()) ToolSettings.setActiveProfileId(context, profile.id)
                    reload()
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
        }
        ToolGap(12)

        if (profiles.isEmpty()) {
            EmptyState(
                title = tr("No profiles yet", "هنوز پروفایلی ساخته نشده"),
                subtitle = tr("Create a profile to group your servers", "برای دسته‌بندی سرورها یک پروفایل بسازید"),
                icon = Icons.Rounded.Search
            )
        }
        profiles.forEach { profile ->
            val isActive = profile.id == activeId
            SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(profile.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        val names = servers.filter { it.id in profile.serverIds }
                            .joinToString("، ") { it.name.ifBlank { it.host } }
                        Text(
                            if (names.isBlank()) tr("No servers", "بدون سرور") else names,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isActive) {
                        Text(
                            tr("Active", "فعال"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    } else {
                        SoftButton(
                            text = tr("Activate", "فعال‌سازی"),
                            onClick = {
                                ToolSettings.setActiveProfileId(context, profile.id)
                                reload()
                            },
                            height = 36
                        )
                    }
                    IconButton(onClick = {
                        ToolSettings.saveProfiles(context, profiles.filterNot { it.id == profile.id })
                        if (isActive) ToolSettings.setActiveProfileId(context, "")
                        reload()
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = tr("Delete", "حذف"), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        if (profiles.isNotEmpty()) {
            Text(
                tr("The active profile filters the Home tab server list.", "پروفایل فعال، فهرست سرورها را در تب خانه فیلتر می‌کند."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Locked servers
// ---------------------------------------------------------------------------

@Composable
fun LockedServersScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    var locked by remember { mutableStateOf(ToolSettings.lockedServers(context)) }

    ToolsPage(
        title = tr("Locked servers", "سرورهای قفل‌شده"),
        onBack = onBack,
        subtitle = tr("Opening a locked server asks for your PIN, pattern or fingerprint first", "باز کردن سرور قفل‌شده ابتدا رمز، الگو یا اثر انگشت شما را می‌خواهد")
    ) {
        if (servers.isEmpty()) {
            EmptyState(
                title = tr("No servers", "سروری وجود ندارد"),
                subtitle = tr("Add a server first", "ابتدا یک سرور اضافه کنید"),
                icon = Icons.Rounded.Search
            )
        }
        SectionCard {
            servers.forEach { server ->
                SwitchRow(
                    title = server.name.ifBlank { server.host },
                    subtitle = "${server.host}:${server.port}",
                    checked = server.id in locked,
                    onCheckedChange = { on ->
                        ToolSettings.setServerLocked(context, server.id, on)
                        locked = ToolSettings.lockedServers(context)
                    }
                )
            }
        }
        ToolGap(10)
        Text(
            tr("Note: app lock must be enabled (PIN or pattern) for server locking to take effect.", "نکته: برای کارکرد قفل سرور، قفل برنامه (رمز یا الگو) باید فعال باشد."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------------------------------------------------------------------------
// Encrypted backup of servers
// ---------------------------------------------------------------------------

@Composable
fun EncryptedBackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var files by remember { mutableStateOf(listBackups(context)) }

    fun export() {
        if (password.length < 6 || busy) {
            message = tr("Use a password of at least 6 characters", "رمز باید حداقل ۶ کاراکتر باشد")
            return
        }
        busy = true
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val servers = app.serverRepository.exportAll()
                    val plain = json.encodeToString(ListSerializer(ServerConfig.serializer()), servers).toByteArray(Charsets.UTF_8)
                    val encrypted = FileCrypto.encryptBytes(plain, password)
                    val file = File(ToolSettings.exportDir(context), "driveb-backup-${System.currentTimeMillis()}.drvb")
                    file.writeBytes(encrypted)
                    file to servers.size
                }
            }
            result.onSuccess { (file, count) ->
                message = tr(
                    "Backup saved: ${file.name} (${trNumber(count)} servers)",
                    "پشتیبان ذخیره شد: ${file.name} (${trNumber(count)} سرور)"
                )
                files = listBackups(context)
            }.onFailure {
                message = tr("Backup failed: ${it.message ?: "unknown error"}", "پشتیبان‌گیری ناموفق بود: ${it.message ?: "خطای نامشخص"}")
            }
            busy = false
        }
    }

    fun restore(file: File) {
        if (password.isBlank() || busy) {
            message = tr("Enter the password of the backup first", "ابتدا رمز پشتیبان را وارد کنید")
            return
        }
        busy = true
        message = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val plain = FileCrypto.decryptBytes(file.readBytes(), password)
                    val list = json.decodeFromString(ListSerializer(ServerConfig.serializer()), String(plain, Charsets.UTF_8))
                    val existing = app.serverRepository.exportAll()
                    val keys = existing.map { "${it.protocol}|${it.host}|${it.port}|${it.username}" }.toSet()
                    val fresh = list.filter { "${it.protocol}|${it.host}|${it.port}|${it.username}" !in keys }
                    app.serverRepository.importAll(fresh)
                    fresh.size
                }
            }
            result.onSuccess { count ->
                message = tr("${trNumber(count)} new servers restored", "${trNumber(count)} سرور جدید بازیابی شد")
            }.onFailure {
                message = tr("Wrong password or corrupted backup file", "رمز اشتباه است یا فایل پشتیبان خراب است")
            }
            busy = false
        }
    }

    ToolsPage(
        title = tr("Encrypted backup", "پشتیبان رمزگذاری‌شده"),
        onBack = onBack,
        subtitle = tr("Export all servers as an AES-256-GCM file protected by your password", "خروجی از همه سرورها در فایلی با رمزگذاری AES-256-GCM و محافظت با رمز شما")
    ) {
        SectionCard {
            AppTextField(
                value = password,
                onValueChange = { password = it },
                label = tr("Backup password", "رمز پشتیبان"),
                isPassword = true
            )
            ToolGap(10)
            GradientButton(
                text = if (busy) tr("Working...", "در حال انجام...") else tr("Create encrypted backup", "ساخت پشتیبان رمزگذاری‌شده"),
                onClick = { export() },
                enabled = !busy && password.length >= 6,
                modifier = Modifier.fillMaxWidth()
            )
            message?.let {
                ToolGap(8)
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ToolGap(12)

        Text(
            tr("Saved backups", "پشتیبان‌های ذخیره‌شده"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        if (files.isEmpty()) {
            EmptyState(
                title = tr("No backup files", "فایل پشتیبانی نیست"),
                subtitle = tr("Create one above, it is stored in the Exports folder", "در بالا یکی بسازید؛ در پوشه Exports ذخیره می‌شود"),
                icon = Icons.Rounded.EnhancedEncryption
            )
        }
        files.forEach { file ->
            SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(file.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${Format.size(file.length())} • ${Format.date(file.lastModified())}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SoftButton(
                        text = tr("Restore", "بازیابی"),
                        onClick = { restore(file) },
                        enabled = !busy && password.isNotBlank(),
                        height = 38
                    )
                }
            }
        }
    }
}

private fun listBackups(context: android.content.Context): List<File> =
    ToolSettings.exportDir(context).listFiles()
        ?.filter { it.isFile && it.name.endsWith(".drvb") }
        ?.sortedByDescending { it.lastModified() }
        ?: emptyList()

// ---------------------------------------------------------------------------
// Integrations
// ---------------------------------------------------------------------------

@Composable
fun IntegrationsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tgToken by remember { mutableStateOf(ToolSettings.telegramToken(context)) }
    var tgChatId by remember { mutableStateOf(ToolSettings.telegram(context).chatId) }
    var tgNotify by remember { mutableStateOf(ToolSettings.telegram(context).notifyAlerts) }
    var tgBusy by remember { mutableStateOf(false) }
    var tgMessage by remember { mutableStateOf<String?>(null) }

    var baleToken by remember { mutableStateOf(ToolSettings.baleToken(context)) }
    var baleChatId by remember { mutableStateOf(ToolSettings.telegram(context).baleChatId) }
    var baleNotify by remember { mutableStateOf(ToolSettings.telegram(context).notifyBale) }
    var baleBusy by remember { mutableStateOf(false) }
    var baleMessage by remember { mutableStateOf<String?>(null) }

    fun saveTelegram() {
        val next = ToolSettings.telegram(context).copy(
            tokenEnc = if (tgToken.isBlank()) "" else ToolSettings.encryptSecret(tgToken.trim()),
            chatId = tgChatId.trim(),
            notifyAlerts = tgNotify
        )
        ToolSettings.saveTelegram(context, next)
        tgMessage = tr("Telegram settings saved", "تنظیمات تلگرام ذخیره شد")
    }

    fun testTelegram() {
        if (tgBusy) return
        tgBusy = true
        tgMessage = tr("Testing...", "در حال تست...")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { TelegramClient.test(tgToken.trim(), tgChatId.trim()) }.getOrElse { it.message ?: "Error" }
            }
            tgMessage = result
            tgBusy = false
        }
    }

    fun saveBale() {
        val next = ToolSettings.telegram(context).copy(
            baleTokenEnc = if (baleToken.isBlank()) "" else ToolSettings.encryptSecret(baleToken.trim()),
            baleChatId = baleChatId.trim(),
            notifyBale = baleNotify
        )
        ToolSettings.saveTelegram(context, next)
        baleMessage = tr("Bale settings saved", "تنظیمات بله ذخیره شد")
    }

    fun testBale() {
        if (baleBusy) return
        baleBusy = true
        baleMessage = tr("Testing...", "در حال تست...")
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { BaleClient.test(baleToken.trim(), baleChatId.trim()) }.getOrElse { it.message ?: "Error" }
            }
            baleMessage = result
            baleBusy = false
        }
    }

    ToolsPage(
        title = tr("Integrations", "یکپارچه‌سازی‌ها"),
        onBack = onBack,
        subtitle = tr("Telegram and Bale alerts, S3 storage and Nextcloud over WebDAV", "هشدار تلگرام و بله، فضای S3 و Nextcloud با WebDAV")
    ) {
        SectionCard {
            Text(tr("Telegram alert bot", "ربات هشدار تلگرام"), style = MaterialTheme.typography.titleSmall)
            ToolGap(4)
            Text(
                tr("Create a bot with @BotFather, send it a message and get your chat id with @userinfobot.", "با @BotFather یک ربات بسازید، به آن پیام بدهید و chat id را با @userinfobot بگیرید."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ToolGap(8)
            AppTextField(
                value = tgToken,
                onValueChange = { tgToken = it },
                label = tr("Bot token", "توکن ربات"),
                isPassword = true
            )
            ToolGap(8)
            AppTextField(
                value = tgChatId,
                onValueChange = { tgChatId = it },
                label = tr("Chat ID", "شناسه چت (Chat ID)")
            )
            ToolGap(4)
            SwitchRow(
                title = tr("Send server alerts to Telegram", "ارسال هشدارهای سرور به تلگرام"),
                subtitle = tr("Resource alerts and site downtime are sent to the bot", "هشدار منابع و قطعی سایت‌ها به ربات ارسال می‌شود"),
                checked = tgNotify,
                onCheckedChange = { tgNotify = it }
            )
            ToolGap(6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(
                    text = tr("Save", "ذخیره"),
                    onClick = { saveTelegram() },
                    modifier = Modifier.weight(1f)
                )
                SoftButton(
                    text = if (tgBusy) tr("Testing...", "در حال تست...") else tr("Test", "تست"),
                    onClick = { testTelegram() },
                    enabled = !tgBusy && tgToken.isNotBlank() && tgChatId.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
            }
            tgMessage?.let {
                ToolGap(8)
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ToolGap(12)

        SectionCard {
            Text(tr("Bale alert bot", "ربات هشدار بله"), style = MaterialTheme.typography.titleSmall)
            ToolGap(4)
            Text(
                tr(
                    "Bale has a Telegram-compatible bot API. Create a bot with @BotFather in Bale, send it a message and enter its token and Chat ID here.",
                    "بله هم API ربات سازگار با تلگرام دارد. در بله با @BotFather ربات بسازید، به آن پیام بدهید و توکن و Chat ID را اینجا وارد کنید."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ToolGap(8)
            AppTextField(
                value = baleToken,
                onValueChange = { baleToken = it },
                label = tr("Bale bot token", "توکن ربات بله"),
                isPassword = true
            )
            ToolGap(8)
            AppTextField(
                value = baleChatId,
                onValueChange = { baleChatId = it },
                label = tr("Bale chat ID", "شناسه چت بله (Chat ID)")
            )
            ToolGap(4)
            SwitchRow(
                title = tr("Send server alerts to Bale", "ارسال هشدارهای سرور به بله"),
                subtitle = tr("Resource alerts and site downtime are sent to the Bale bot", "هشدار منابع و قطعی سایت‌ها به ربات بله ارسال می‌شود"),
                checked = baleNotify,
                onCheckedChange = { baleNotify = it }
            )
            ToolGap(6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(
                    text = tr("Save", "ذخیره"),
                    onClick = { saveBale() },
                    modifier = Modifier.weight(1f)
                )
                SoftButton(
                    text = if (baleBusy) tr("Testing...", "در حال تست...") else tr("Test", "تست"),
                    onClick = { testBale() },
                    enabled = !baleBusy && baleToken.isNotBlank() && baleChatId.isNotBlank(),
                    modifier = Modifier.weight(1f)
                )
            }
            baleMessage?.let {
                ToolGap(8)
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ToolGap(12)

        SectionCard {
            Text(tr("S3 / MinIO / B2 / R2 storage", "فضای S3 / MinIO / B2 / R2"), style = MaterialTheme.typography.titleSmall)
            ToolGap(6)
            Text(
                tr("Add a server and choose S3 as the protocol. The host is the endpoint, username is the Access Key, password is the Secret Key and the Region is entered in the connection form.", "یک سرور اضافه کنید و پروتکل S3 را انتخاب کنید. آدرس سرور همان Endpoint، نام کاربری Access Key، رمز Secret Key و Region در فرم اتصال وارد می‌شود."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ToolGap(12)

        SectionCard {
            Text(tr("Nextcloud / ownCloud", "Nextcloud / ownCloud"), style = MaterialTheme.typography.titleSmall)
            ToolGap(6)
            Text(
                tr("Add a server with the WebDAV protocol and use the address https://your-cloud.tld/remote.php/dav/files/USERNAME with your cloud login.", "سروری با پروتکل WebDAV اضافه کنید و آدرس https://your-cloud.tld/remote.php/dav/files/USERNAME را با نام کاربری Cloud خود وارد کنید."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
