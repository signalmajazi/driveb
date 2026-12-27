package ir.driveb.app.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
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
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.tools.ToolsWorkers
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.theme.DriveBTheme
import java.util.Locale

/** Lets the user choose which server a home-screen widget shows. */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // The launcher only treats the widget as added when the result is RESULT_OK.
        setResult(RESULT_CANCELED)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val app = application as App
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
                    WidgetConfigContent(
                        servers = app.serverRepository.servers.collectAsState(initial = emptyList()).value,
                        initialServerId = remember { ToolSettings.widgetServerId(this, widgetId) },
                        onCancel = { finish() },
                        onSelected = { serverId ->
                            ToolSettings.setWidgetServerId(this, widgetId, serverId)
                            WidgetProvider.updateAll(this)
                            // Fetch fresh stats for the newly chosen server right away.
                            runCatching { ToolsWorkers.refreshWidgetsNow(this) }
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                            )
                            finish()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetConfigContent(
    servers: List<ServerConfig>,
    initialServerId: Long,
    onSelected: (Long) -> Unit,
    onCancel: () -> Unit
) {
    var selected by remember { mutableStateOf(initialServerId) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                tr("Server stats widget", "ابزارک آمار سرور"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                tr(
                    "Choose which server this widget should show on your home screen. It shows CPU, RAM, disk and uptime, and tapping it opens the server panel. You can change the server later with the pencil icon on the widget.",
                    "سروری را انتخاب کنید که این ابزارک روی صفحهٔ اصلی گوشی نشان دهد. CPU، رم، دیسک و مدت روشن‌بودن سرور را نمایش می‌دهد و با زدن روی آن، پنل سرور باز می‌شود. بعداً هم با آیکون مداد روی ابزارک می‌توانید سرور آن را عوض کنید."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ToolGap(4)
            ServerChips(servers = servers, selectedId = selected, onSelect = { selected = it })
            ToolGap(4)
            GradientButton(
                text = tr("Save widget", "ذخیرهٔ ابزارک"),
                onClick = { if (selected > 0L) onSelected(selected) },
                enabled = selected > 0L,
                modifier = Modifier.fillMaxWidth(),
                height = 46
            )
            SoftButton(
                text = tr("Cancel", "انصراف"),
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
                height = 44
            )
            if (servers.isEmpty()) {
                Text(
                    tr("Add a server in the app first, then add the widget again.", "ابتدا در برنامه یک سرور اضافه کنید، سپس ابزارک را دوباره اضافه کنید."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                tr(
                    "Tip: after placing it you can resize the widget from its edges — it automatically picks the readable layout for any size.",
                    "نکته: بعد از قرار دادن روی صفحه، از لبه‌های ابزارک می‌توانید اندازه‌اش را تغییر دهید؛ چیدمان متناسب با اندازه خودکار انتخاب می‌شود."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
