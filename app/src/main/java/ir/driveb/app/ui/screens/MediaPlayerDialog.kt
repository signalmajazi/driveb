package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.tr
import android.media.MediaPlayer
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ir.driveb.app.ui.components.AppDialog as Dialog

@Composable
fun MediaPlayerDialog(preview: PreviewData.Media, onDismiss: () -> Unit) {
    MediaPlayerDialog(
        name = preview.name,
        source = preview.file.absolutePath,
        isVideo = preview.isVideo,
        isUrl = false,
        cacheKey = preview.file,
        onDismiss = onDismiss
    )
}

@Composable
fun MediaPlayerDialog(preview: PreviewData.Stream, onDismiss: () -> Unit) {
    MediaPlayerDialog(
        name = preview.name,
        source = preview.url,
        isVideo = preview.isVideo,
        isUrl = true,
        cacheKey = preview.url,
        onDismiss = onDismiss
    )
}

@Composable
private fun MediaPlayerDialog(
    name: String,
    source: String,
    isVideo: Boolean,
    isUrl: Boolean,
    cacheKey: Any,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var isPlaying by remember { mutableStateOf(false) }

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
                if (isVideo) {
                    val videoView = remember(cacheKey) {
                        VideoView(context).apply {
                            val controller = MediaController(context)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoPath(source)
                            setOnPreparedListener { mp ->
                                mp.isLooping = false
                                isPlaying = true
                                start()
                            }
                            setOnCompletionListener { isPlaying = false }
                            setOnErrorListener { _, _, _ ->
                                error = tr("Video playback failed", "پخش ویدیو ناموفق بود")
                                true
                            }
                        }
                    }
                    DisposableEffect(cacheKey) {
                        onDispose { runCatching { videoView.stopPlayback() } }
                    }
                    AndroidView(
                        factory = { videoView },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                    )
                } else {
                    var player by remember { mutableStateOf<MediaPlayer?>(null) }
                    DisposableEffect(cacheKey) {
                        val mp = MediaPlayer()
                        try {
                            if (isUrl) mp.setDataSource(context, android.net.Uri.parse(source))
                            else mp.setDataSource(source)
                            mp.prepare()
                            mp.isLooping = false
                            mp.start()
                            isPlaying = true
                            mp.setOnCompletionListener { isPlaying = false }
                        } catch (e: Exception) {
                            error = tr("Audio playback failed", "پخش صوت ناموفق بود")
                            runCatching { mp.release() }
                        }
                        player = mp
                        onDispose {
                            runCatching { if (mp.isPlaying) mp.stop() }
                            runCatching { mp.release() }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(16.dp))
                        IconButton(onClick = {
                            val mp = player ?: return@IconButton
                            try {
                                if (mp.isPlaying) {
                                    mp.pause()
                                    isPlaying = false
                                } else {
                                    mp.start()
                                    isPlaying = true
                                }
                            } catch (e: Exception) {
                                error = tr("Playback control failed", "کنترل پخش ناموفق بود")
                            }
                        }) {
                            Icon(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) tr("Pause", "توقف") else tr("Play", "پخش"),
                                modifier = Modifier.size(42.dp)
                            )
                        }
                    }
                }
                val err = error
                if (err != null) {
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}
