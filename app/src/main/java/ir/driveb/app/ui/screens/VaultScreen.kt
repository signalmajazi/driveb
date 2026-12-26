package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.trNumber
import ir.driveb.app.i18n.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.driveb.app.data.VaultItem
import ir.driveb.app.data.VaultManager
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.ScreenHeader
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.util.Format
import ir.driveb.app.util.LocalStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VaultScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember {
        mutableStateOf(
            try {
                VaultManager.list(context)
            } catch (e: Exception) {
                emptyList<VaultItem>()
            }
        )
    }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                busy = true
                val imported = withContext(Dispatchers.IO) {
                    var count = 0
                    for (uri in uris) {
                        val ok = runCatching {
                            val name = LocalStorage.displayName(context, uri)
                                ?: "file_${System.currentTimeMillis()}"
                            var saved = false
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                VaultManager.importFile(context, input, name)
                                saved = true
                            }
                            saved
                        }.getOrDefault(false)
                        if (ok) count++
                    }
                    count
                }
                entries = try {
                    VaultManager.list(context)
                } catch (e: Exception) {
                    entries
                }
                busy = false
                message = if (imported > 0) tr("$imported file(s) encrypted and saved", "${trNumber(imported)} فایل رمزنگاری و ذخیره شد") else tr("Adding the file failed", "افزودن فایل ناموفق بود")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        ScreenHeader(
            title = tr("Encrypted vault", "گاوصندوق رمزنگاری‌شده"),
            subtitle = tr("AES-256-GCM with an on-device key", "AES-256-GCM با کلید داخل دستگاه"),
            onBack = onBack
        )
        Spacer(Modifier.height(8.dp))

        val banner = message
        if (banner != null) {
            SectionCard(padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { message = null }) { Text(tr("OK", "باشه")) }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        SectionCard {
            Text(
                tr(
                    "Files here are encrypted with the device's secure key and can only be opened by DriveB. Extract a file to app storage to use or view it.",
                    "فایل‌ها در این بخش با کلید امن دستگاه رمزنگاری می‌شوند و فقط از همین برنامه قابل بازگشایی هستند. برای مشاهده یا استفاده از فایل، آن را در حافظه برنامه استخراج کنید."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftButton(
                    text = tr("Add file to vault", "افزودن فایل به گاوصندوق"),
                    onClick = { picker.launch(arrayOf("*/*")) },
                    icon = Icons.Rounded.Add,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                )
                if (busy) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (entries.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                EmptyState(
                    title = tr("Vault is empty", "گاوصندوق خالی است"),
                    subtitle = tr("Use the button above to encrypt and keep important files here.", "با دکمه بالا فایل‌های مهم را رمزنگاری و اینجا نگه دارید."),
                    icon = Icons.Rounded.Lock
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(entries, key = { it.file.absolutePath }) { item ->
                    VaultRow(
                        item = item,
                        onExport = {
                            scope.launch {
                                busy = true
                                val exported = withContext(Dispatchers.IO) {
                                    runCatching {
                                        VaultManager.export(context, item, LocalStorage.downloadDir(context))
                                    }.getOrNull()
                                }
                                busy = false
                                message = if (exported != null) {
                                    tr("Saved to app storage: ${exported.name}", "در حافظه برنامه ذخیره شد: ${exported.name}")
                                } else {
                                    tr("Extracting the file failed", "استخراج فایل ناموفق بود")
                                }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                val deleted = withContext(Dispatchers.IO) {
                                    runCatching { VaultManager.delete(item) }.isSuccess
                                }
                                entries = try {
                                    VaultManager.list(context)
                                } catch (e: Exception) {
                                    entries
                                }
                                message = if (deleted) tr("File removed from the vault", "فایل از گاوصندوق حذف شد")
                                else tr("Deleting the file failed", "حذف فایل ناموفق بود")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultRow(
    item: VaultItem,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TintedIconBox(icon = Icons.Rounded.Lock, size = 42)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Format.size(item.size)} • ${Format.date(item.modifiedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onExport) {
                Icon(Icons.Rounded.Download, contentDescription = tr("Extract", "استخراج"))
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.Delete,
                    contentDescription = tr("Delete", "حذف"),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
