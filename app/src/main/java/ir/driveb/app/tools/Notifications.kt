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
import ir.driveb.app.i18n.tr

/** Builds the compact local notification used by monitors, alerts and workers. */
object Notifications {
    // v2: the v1 channel is never renamed by the system once created, so a new id lets
    // the localized name/description take effect for existing installs too.
    const val CHANNEL_TOOLS = "driveb_tools_v2"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_TOOLS) == null) {
                val channel = NotificationChannel(
                    CHANNEL_TOOLS,
                    tr("DriveB tools", "ابزارهای DriveB"),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = tr("Monitoring, backups, subscriptions and alerts", "پایش، پشتیبان‌گیری، اشتراک‌ها و هشدارها")
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    /** [openTools] opens the Tools tab when the notification is tapped. */
    fun show(context: Context, id: Int, title: String, text: String, openTools: Boolean = false) {
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openTools) putExtra(MainActivity.EXTRA_OPEN_TAB, "tools")
        }
        val pending = PendingIntent.getActivity(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_TOOLS)
            .setSmallIcon(R.drawable.ic_notification)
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
