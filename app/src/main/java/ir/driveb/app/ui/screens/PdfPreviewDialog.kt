package ir.driveb.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.driveb.app.ui.components.AppDialog as Dialog
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Renders PDF pages on device with Android's PdfRenderer; nothing leaves the phone. */
@Composable
fun PdfPreviewDialog(name: String, file: File, onDismiss: () -> Unit) {
    var pageIndex by remember { mutableStateOf(0) }
    var pageCount by remember { mutableStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Keep one open renderer for the lifetime of the dialog.
    val renderer = remember(file) {
        runCatching {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            PdfRenderer(fd).also { pageCount = it.pageCount }
        }.getOrElse {
            error = tr("Could not open PDF", "باز کردن PDF ممکن نشد")
            null
        }
    }
    DisposableEffect(file) {
        onDispose { runCatching { renderer?.close() } }
    }

    LaunchedEffect(pageIndex, renderer) {
        val r = renderer ?: return@LaunchedEffect
        bitmap = null
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (pageIndex !in 0 until r.pageCount) return@runCatching null
                r.openPage(pageIndex).use { page ->
                    val width = 1200
                    val height = (width.toDouble() * page.height / page.width).toInt().coerceIn(100, 4000)
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
        if (result.isFailure) {
            error = tr("Could not render this page", "نمایش این صفحه ممکن نشد")
        } else {
            bitmap = result.getOrNull()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = tr("Close", "بستن"))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp, max = 460.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = bitmap
                    val err = error
                    when {
                        err != null -> Text(
                            err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        bmp != null -> Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = name,
                            modifier = Modifier.fillMaxWidth()
                        )
                        pageCount > 0 -> CircularProgressIndicator()
                        else -> Text(tr("PDF is empty", "PDF خالی است"), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (pageCount > 1) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (pageIndex > 0) pageIndex-- },
                            enabled = pageIndex > 0
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = tr("Previous page", "صفحه قبل"))
                        }
                        Text(
                            tr("Page ${pageIndex + 1} of $pageCount", "صفحه ${trNumber(pageIndex + 1)} از ${trNumber(pageCount)}"),
                            style = MaterialTheme.typography.bodySmall
                        )
                        IconButton(
                            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                            enabled = pageIndex < pageCount - 1
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = tr("Next page", "صفحه بعد"))
                        }
                    }
                }
            }
        }
    }
}
