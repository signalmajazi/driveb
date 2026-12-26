package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.trNumber
import ir.driveb.app.i18n.tr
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.transfer.TransferDirection
import ir.driveb.app.transfer.TransferManager
import ir.driveb.app.transfer.TransferStatus
import ir.driveb.app.transfer.TransferTask
import ir.driveb.app.util.Format

@Composable
fun TransfersScreen(transferManager: TransferManager) {
    val tasks by transferManager.tasks.collectAsStateWithLifecycle()
    val active = tasks.filter { it.status == TransferStatus.RUNNING || it.status == TransferStatus.QUEUED }
    val finished = tasks.filter { it.status == TransferStatus.DONE || it.status == TransferStatus.FAILED || it.status == TransferStatus.CANCELED }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TintedIconBox(icon = Icons.Rounded.SwapVert, size = 48, iconSize = 26)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("Transfers", "انتقال‌ها"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (active.isEmpty()) tr("No transfers in progress", "هیچ انتقالی در حال انجام نیست")
                        else tr("${active.size} active", "${trNumber(active.size)} انتقال در حال انجام"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (tasks.isEmpty()) {
            item(key = "empty") {
                SectionCard {
                    EmptyState(
                        title = tr("No transfers yet", "لیست انتقال‌ها خالی است"),
                        subtitle = tr("Uploaded and downloaded files appear here with progress, speed, cancel and retry controls.", "فایل‌های دانلود یا آپلود شده اینجا با پیشرفت، سرعت و امکان لغو یا تلاش مجدد نمایش داده می‌شوند."),
                        icon = Icons.Rounded.SwapVert
                    )
                }
            }
        }

        if (active.isNotEmpty()) {
            item(key = "active_title") {
                SectionTitle(tr("In progress", "در حال انتقال"))
            }
            items(active, key = { "a_${it.id}" }) { task ->
                TransferCard(
                    task = task,
                    onCancel = { transferManager.cancel(task.id) },
                    onRetry = { transferManager.retry(task.id) }
                )
            }
        }

        if (finished.isNotEmpty()) {
            item(key = "finished_title") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionTitle(tr("History", "تاریخچه"), modifier = Modifier.weight(1f))
                    SoftButton(
                        text = tr("Clear", "پاک کردن"),
                        onClick = { transferManager.clearFinished() },
                        height = 36
                    )
                }
            }
            items(finished, key = { "f_${it.id}" }) { task ->
                TransferCard(
                    task = task,
                    onCancel = { transferManager.cancel(task.id) },
                    onRetry = { transferManager.retry(task.id) }
                )
            }
        }
    }
}

@Composable
private fun TransferCard(
    task: TransferTask,
    onCancel: () -> Unit,
    onRetry: () -> Unit
) {
    val isDownload = task.direction == TransferDirection.DOWNLOAD
    val accent = if (isDownload) Color(0xFF2563EB) else Color(0xFF0E9F6E)
    val progress = if (task.totalBytes > 0L) {
        (task.bytesDone.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    SectionCard(padding = 14) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIconBox(
                icon = if (isDownload) Icons.Rounded.Download else Icons.Rounded.Upload,
                tint = accent,
                size = 42
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${if (isDownload) tr("Download", "دانلود") else tr("Upload", "آپلود")} • ${task.serverName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when (task.status) {
                TransferStatus.RUNNING, TransferStatus.QUEUED -> {
                    IconButton(onClick = onCancel) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = tr("Cancel", "لغو"),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
                TransferStatus.FAILED, TransferStatus.CANCELED -> {
                    IconButton(onClick = onRetry) {
                        Icon(Icons.Rounded.Refresh, contentDescription = tr("Retry", "تلاش مجدد"), tint = accent)
                    }
                }
                TransferStatus.DONE -> {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = tr("Done", "انجام شد"),
                        tint = Color(0xFF0E9F6E),
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        when (task.status) {
            TransferStatus.RUNNING -> {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = accent,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr("${Format.size(task.bytesDone)} of ${Format.size(task.totalBytes)}", "${Format.size(task.bytesDone)} از ${Format.size(task.totalBytes)}"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (task.speedBps > 0) tr("${Format.speed(task.speedBps)}/s", "${Format.speed(task.speedBps)}/ث") else tr("Connecting...", "در حال اتصال..."),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            TransferStatus.QUEUED -> {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = accent,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    tr("Queued...", "در صف انتظار..."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TransferStatus.DONE -> {
                Text(
                    tr("Done • ${Format.size(task.bytesDone)}", "انجام شد • ${Format.size(task.bytesDone)}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF0E9F6E),
                    fontWeight = FontWeight.SemiBold
                )
            }
            TransferStatus.FAILED -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = task.error ?: tr("Transfer error", "خطا در انتقال"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TransferStatus.CANCELED -> {
                Text(
                    tr("Canceled", "لغو شد"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
