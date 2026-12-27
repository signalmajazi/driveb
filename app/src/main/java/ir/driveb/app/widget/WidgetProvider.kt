package ir.driveb.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import ir.driveb.app.MainActivity
import ir.driveb.app.R
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.tools.ServerStatsSnapshot
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.tools.ToolsWorkers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home-screen widget that shows a compact resource snapshot (CPU, RAM, disk, uptime)
 * of one chosen server in a light glass-style card. Data comes from the cached snapshot
 * written by the server panel, the alert worker and the periodic stats worker.
 */
class WidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds.toList())
        // The system asks for an update every 30 minutes; refresh the numbers in the
        // background at the same time instead of only re-reading the cache.
        runCatching { ToolsWorkers.refreshWidgetsNow(context) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        // The launcher calls this whenever the user resizes the widget: pick the
        // compact or the regular layout for the new height so nothing gets clipped.
        runCatching { appWidgetManager.updateAppWidget(appWidgetId, build(context, appWidgetId)) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            runCatching { ToolSettings.removeWidget(context, id) }
        }
    }

    override fun onEnabled(context: Context) {
        updateAll(context)
    }

    companion object {
        private const val FRESH_WINDOW_MS = 2 * 60 * 60 * 1000L
        /** Below this height the compact 4x3 layout is used so the footer stays visible. */
        private const val COMPACT_MAX_HEIGHT_DP = 240
        /** Below this width the regular tiles are too cramped, use the compact layout. */
        private const val COMPACT_MAX_WIDTH_DP = 240
        private val ONLINE_COLOR = Color.parseColor("#0F766E")
        private val OFFLINE_COLOR = Color.parseColor("#B91C1C")
        private val STALE_COLOR = Color.parseColor("#B45309")

        /** Re-renders every placed widget from the cached snapshots. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, WidgetProvider::class.java)).toList()
            }.getOrDefault(emptyList())
            updateWidgets(context, manager, ids)
        }

        private fun updateWidgets(context: Context, manager: AppWidgetManager, ids: List<Int>) {
            if (ids.isEmpty()) return
            ToolSettings.init(context)
            ToolSettings.applyCachedLanguage(context)
            for (id in ids) {
                runCatching { manager.updateAppWidget(id, build(context, id)) }
            }
        }

        private fun build(context: Context, widgetId: Int): RemoteViews {
            val useCompact = runCatching {
                val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                // Default to the compact layout: it always fits, while the regular
                // layout needs about 230dp of height and must never be clipped.
                height <= 0 || width <= 0 || height < COMPACT_MAX_HEIGHT_DP || width < COMPACT_MAX_WIDTH_DP
            }.getOrDefault(true)
            val layout = if (useCompact) R.layout.widget_server_compact else R.layout.widget_server
            val views = RemoteViews(context.packageName, layout)
            val serverId = runCatching { ToolSettings.widgetServerId(context, widgetId) }.getOrDefault(0L)
            val snapshot = if (serverId > 0L) runCatching { ToolSettings.statsFor(context, serverId) }.getOrNull() else null

            val openIntent = if (serverId > 0L) {
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(MainActivity.EXTRA_OPEN_VPS, serverId)
                }
            } else {
                Intent(context, WidgetConfigActivity::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
            }
            val pending = PendingIntent.getActivity(
                context,
                widgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)

            // The pencil button always opens the configuration screen so the server
            // shown by an already-placed widget can be changed without removing it.
            val editIntent = Intent(context, WidgetConfigActivity::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            val editPending = PendingIntent.getActivity(
                context,
                widgetId + 100_000,
                editIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_edit, editPending)

            views.setTextViewText(R.id.widget_cpu_label, tr("CPU", "پردازنده"))
            views.setTextViewText(R.id.widget_ram_label, tr("RAM", "رم"))
            views.setTextViewText(R.id.widget_disk_label, tr("Disk", "دیسک"))
            views.setTextViewText(R.id.widget_uptime_label, tr("Uptime", "آپ‌تایم"))

            when {
                serverId <= 0L -> {
                    views.setTextViewText(R.id.widget_title, "DriveB")
                    views.setTextViewText(R.id.widget_subtitle, tr("Choose a server", "یک سرور انتخاب کنید"))
                    views.setTextViewText(
                        R.id.widget_message,
                        tr(
                            "Tap here or the pencil icon to pick which server this widget shows",
                            "برای انتخاب سروری که این ابزارک نشان دهد، روی این متن یا آیکون مداد بزنید"
                        )
                    )
                    views.setViewVisibility(R.id.widget_status, View.GONE)
                    views.setViewVisibility(R.id.widget_metrics, View.GONE)
                    views.setTextViewText(R.id.widget_footer, "")
                }
                snapshot == null -> {
                    views.setTextViewText(R.id.widget_title, "DriveB")
                    views.setTextViewText(R.id.widget_subtitle, tr("Waiting for data", "در انتظار داده"))
                    views.setTextViewText(
                        R.id.widget_message,
                        tr(
                            "Open the server panel once to load the stats. The pencil icon changes the server.",
                            "یک بار پنل سرور را باز کنید تا آمار بارگذاری شود. آیکون مداد سرور ابزارک را عوض می‌کند."
                        )
                    )
                    views.setViewVisibility(R.id.widget_status, View.GONE)
                    views.setViewVisibility(R.id.widget_metrics, View.GONE)
                    views.setTextViewText(R.id.widget_footer, "")
                }
                !hasData(snapshot) -> {
                    views.setTextViewText(R.id.widget_title, snapshot.serverName.ifBlank { "DriveB" })
                    views.setTextViewText(R.id.widget_subtitle, tr("Server is unreachable", "سرور در دسترس نیست"))
                    views.setTextViewText(
                        R.id.widget_message,
                        tr(
                            "Last check failed. Tap to open the server panel, or the pencil icon to change the server.",
                            "آخرین بررسی ناموفق بود. برای باز کردن پنل سرور بزنید یا با آیکون مداد سرور را عوض کنید."
                        )
                    )
                    views.setViewVisibility(R.id.widget_status, View.VISIBLE)
                    views.setTextViewText(R.id.widget_status, tr("Offline", "آفلاین"))
                    views.setTextColor(R.id.widget_status, OFFLINE_COLOR)
                    views.setViewVisibility(R.id.widget_metrics, View.GONE)
                    views.setTextViewText(R.id.widget_footer, updatedLabel(snapshot.updatedAt))
                }
                else -> {
                    views.setTextViewText(R.id.widget_title, snapshot.serverName.ifBlank { "DriveB" })
                    val subtitle = listOf(snapshot.hostname, snapshot.osName).filter { it.isNotBlank() }.joinToString(" • ")
                    views.setTextViewText(R.id.widget_subtitle, subtitle)
                    views.setViewVisibility(R.id.widget_message, View.GONE)
                    views.setViewVisibility(R.id.widget_metrics, View.VISIBLE)

                    val fresh = snapshot.updatedAt > 0L && System.currentTimeMillis() - snapshot.updatedAt <= FRESH_WINDOW_MS
                    views.setViewVisibility(R.id.widget_status, View.VISIBLE)
                    views.setTextViewText(
                        R.id.widget_status,
                        if (fresh) tr("Live", "آنلاین") else tr("Old data", "دادهٔ قدیمی")
                    )
                    views.setTextColor(R.id.widget_status, if (fresh) ONLINE_COLOR else STALE_COLOR)

                    val cpu = snapshot.cpuPercent.coerceIn(0.0, 100.0).toInt()
                    val ram = (snapshot.memPercent * 100f).toInt().coerceIn(0, 100)
                    val disk = (snapshot.diskPercent * 100f).toInt().coerceIn(0, 100)
                    views.setTextViewText(R.id.widget_cpu_value, percent(cpu))
                    views.setTextViewText(R.id.widget_ram_value, percent(ram))
                    views.setTextViewText(R.id.widget_disk_value, percent(disk))
                    views.setProgressBar(R.id.widget_cpu_bar, 100, cpu, false)
                    views.setProgressBar(R.id.widget_ram_bar, 100, ram, false)
                    views.setProgressBar(R.id.widget_disk_bar, 100, disk, false)
                    views.setTextViewText(R.id.widget_uptime_value, uptimeShort(snapshot.uptimeSeconds))

                    views.setTextViewText(R.id.widget_footer, updatedLabel(snapshot.updatedAt))
                }
            }
            return views
        }

        private fun percent(value: Int): String = tr("$value%", "${trNumber(value)}٪")

        private fun hasData(s: ServerStatsSnapshot): Boolean =
            s.cpuPercent > 0.0 || s.memTotalKb > 0L || s.diskTotalKb > 0L || s.uptimeSeconds > 0L || s.load1 > 0.0

        private fun updatedLabel(at: Long): String {
            if (at <= 0L) return ""
            val time = SimpleDateFormat("HH:mm", Locale.US).format(Date(at))
            return tr("Updated $time", "به‌روزرسانی $time")
        }

        private fun uptimeShort(seconds: Long): String {
            if (seconds <= 0L) return "—"
            val d = seconds / 86400
            val h = (seconds % 86400) / 3600
            val m = (seconds % 3600) / 60
            return when {
                d > 0L -> tr("${d}d", "${trNumber(d)} روز")
                h > 0L -> tr("${h}h", "${trNumber(h)} ساعت")
                else -> tr("${m}m", "${trNumber(m)} دقیقه")
            }
        }

    }
}
