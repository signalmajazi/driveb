package ir.driveb.app.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import ir.driveb.app.MainActivity
import ir.driveb.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Builds the compact local notification used by monitors, alerts and workers. */
object Notifications {
    const val CHANNEL_TOOLS = "driveb_tools"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_TOOLS) == null) {
                val channel = NotificationChannel(
                    CHANNEL_TOOLS,
                    "DriveB tools",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Monitoring, backups and alerts" }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun show(context: Context, id: Int, title: String, text: String) {
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_TOOLS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.notify(id, notification)
        }
    }
}
