package ir.driveb.app.share

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.driveb.app.App
import ir.driveb.app.data.AppSettings
import ir.driveb.app.i18n.AppLanguage
import ir.driveb.app.i18n.CurrentLanguage
import ir.driveb.app.i18n.tr
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.tools.ServerChips
import ir.driveb.app.tools.ToolGap
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.theme.DriveBTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Receives content from other apps (ACTION_SEND / ACTION_SEND_MULTIPLE) and uploads it
 * to a server chosen by the user. No file is uploaded until the user taps Upload.
 */
class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as App
        val incoming = readIncoming(intent)
        if (incoming.isEmpty()) {
            finish()
            return
        }
        setContent {
            val settings by app.settingsRepository.settings.collectAsState(initial = AppSettings())
            val systemLanguage = remember { Locale.getDefault().language }
            val language = AppLanguage.resolve(settings.language, systemLanguage)
            CurrentLanguage.set(language)
            val darkTheme = when (settings.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val layoutDirection = if (AppLanguage.isRtl(language)) LayoutDirection.Rtl else LayoutDirection.Ltr
            DriveBTheme(darkTheme = darkTheme, accentKey = settings.accent) {
                androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    val servers by app.serverRepository.servers.collectAsState(initial = emptyList())
                    ShareScreen(
                        servers = servers,
                        items = incoming,
                        onCancel = { finish() }
                    )
                }
            }
        }
    }

    /** Extracts text and/or URI items from the incoming intent. */
    private fun readIncoming(intent: Intent?): List<SharedItem> {
        if (intent == null) return emptyList()
        val result = ArrayList<SharedItem>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                if (uri != null) {
                    result.add(SharedItem.UriItem(uri, displayName(uri, intent.type)))
                } else {
                    val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.trim()
                    if (!text.isNullOrEmpty()) result.add(SharedItem.TextItem(text))
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                uris.forEach { uri -> result.add(SharedItem.UriItem(uri, displayName(uri, intent.type))) }
            }
        }
        return result
    }

    private fun displayName(uri: Uri, mime: String?): String {
        val fromProvider = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        val raw = fromProvider ?: uri.lastPathSegment ?: "shared"
        return sanitizeName(raw, mime)
    }

    private fun sanitizeName(raw: String, mime: String?): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\p{Cntrl}]"), "")
            .replace(Regex("[^\\p{L}\\p{N}._ ()-]"), "_")
            .trim()
            .trimStart('.')
            .take(120)
        val safe = base.ifBlank { "shared-${System.currentTimeMillis()}" }
        if (safe.contains('.')) return safe
        return when {
            mime == "image/jpeg" -> "$safe.jpg"
            mime == "image/png" -> "$safe.png"
            mime == "text/plain" -> "$safe.txt"
            else -> safe
        }
    }
}

sealed interface SharedItem {
    data class UriItem(val uri: Uri, val name: String) : SharedItem
    data class TextItem(val text: String) : SharedItem
}

@Composable
private fun ShareScreen(
    servers: List<ServerConfig>,
    items: List<SharedItem>,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    var selectedId by remember { mutableStateOf(servers.firstOrNull()?.id ?: 0L) }
    var remoteDir by remember { mutableStateOf("/") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val summary = remember(items) {
        items.joinToString("، ") {
            when (it) {
                is SharedItem.UriItem -> it.name
                is SharedItem.TextItem -> it.text.take(40)
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                tr("Send to DriveB", "ارسال به DriveB"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                tr("Upload this content to one of your servers", "این محتوا را روی یکی از سرورهای خود آپلود کنید"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SectionCard {
                Text(
                    summary.ifBlank { tr("Shared content", "محتوای به اشتراک گذاشته‌شده") },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4
                )
            }
            ServerChips(servers = servers, selectedId = selectedId, onSelect = { selectedId = it })
            ToolGap(2)
            AppTextField(
                value = remoteDir,
                onValueChange = { remoteDir = it.trim().take(300) },
                label = tr("Remote folder (e.g. /public_html)", "پوشهٔ مقصد (مثلاً /public_html)"),
                keyboardType = KeyboardType.Uri
            )
            ToolGap(4)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton(
                    text = if (busy) tr("Uploading...", "در حال آپلود...") else tr("Upload", "آپلود"),
                    onClick = {
                        if (busy || selectedId <= 0L) return@GradientButton
                        val server = servers.firstOrNull { it.id == selectedId } ?: return@GradientButton
                        busy = true
                        status = tr("Preparing files...", "در حال آماده‌سازی فایل‌ها...")
                        scope.launch {
                            val outcome = runCatching {
                                withContext(Dispatchers.IO) { stage(context, items) }
                            }
                            val files = outcome.getOrElse {
                                status = tr("Could not read the shared file", "خواندن فایل به اشتراک گذاشته‌شده ممکن نشد")
                                busy = false
                                return@launch
                            }
                            val dir = remoteDir.trim().ifBlank { "/" }
                            var queued = 0
                            for (f in files) {
                                runCatching { app.transferManager.upload(server, f, dir) }
                                    .onSuccess { queued++ }
                            }
                            status = if (queued > 0) {
                                tr(
                                    "$queued item(s) added to Transfers",
                                    "${queued} مورد به انتقال‌ها اضافه شد"
                                )
                            } else {
                                tr("Nothing could be queued", "هیچ موردی اضافه نشد")
                            }
                            busy = false
                        }
                    },
                    enabled = !busy && selectedId > 0L && servers.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    height = 46
                )
                SoftButton(
                    text = tr("Cancel", "انصراف"),
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    height = 46
                )
            }
            if (status.isNotBlank()) {
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (servers.isEmpty()) {
                Text(
                    tr("Add a server in DriveB first.", "ابتدا در DriveB یک سرور اضافه کنید."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/**
 * Copies shared content into the app cache so the transfer manager can upload it and
 * receives a stable local file. Text is saved as a .txt file.
 */
private fun stage(context: android.content.Context, items: List<SharedItem>, limitBytes: Long = 2L * 1024 * 1024 * 1024): List<File> {
    val dir = File(context.cacheDir, "share_in").apply { mkdirs() }
    val out = ArrayList<File>()
    val stamp = System.currentTimeMillis()
    items.forEachIndexed { index, item ->
        when (item) {
            is SharedItem.TextItem -> {
                val file = uniqueLocal(dir, "shared-$stamp-${index + 1}.txt")
                file.writeText(item.text)
                out.add(file)
            }
            is SharedItem.UriItem -> {
                val file = uniqueLocal(dir, item.name)
                val input = runCatching { context.contentResolver.openInputStream(item.uri) }.getOrNull() ?: return@forEachIndexed
                input.use { src ->
                    file.outputStream().use { dst ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val read = src.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > limitBytes) {
                                dst.close()
                                file.delete()
                                return@forEachIndexed
                            }
                            dst.write(buffer, 0, read)
                        }
                    }
                }
                if (file.length() > 0L) out.add(file) else file.delete()
            }
        }
    }
    return out
}

private fun uniqueLocal(dir: File, name: String): File {
    var candidate = File(dir, name)
    var counter = 1
    while (candidate.exists()) {
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        candidate = File(dir, "$base-$counter$ext")
        counter++
    }
    return candidate
}
