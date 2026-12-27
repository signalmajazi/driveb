package ir.driveb.app.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Language handling for the bilingual (Persian / English) UI.
 *
 * The app ships two languages hard-coded side by side so every string can be reviewed
 * next to its translation. Screens and helpers call [tr] with the English text first and
 * the Persian text second; the currently selected language picks one of them.
 */
object AppLanguage {
    const val PERSIAN = "fa"
    const val ENGLISH = "en"
    const val SYSTEM = "system"

    /** Stored preference values, in display order. */
    val options = listOf(SYSTEM, PERSIAN, ENGLISH)

    /** Resolve the stored preference to a concrete language code ("fa" or "en"). */
    fun resolve(setting: String, systemLanguage: String = Locale.getDefault().language): String =
        when (setting) {
            PERSIAN -> PERSIAN
            ENGLISH -> ENGLISH
            else -> if (systemLanguage.startsWith("fa", ignoreCase = true)) PERSIAN else ENGLISH
        }

    /** True when the concrete language is right-to-left (Persian). */
    fun isRtl(language: String): Boolean = language == PERSIAN
}

/**
 * Process-wide resolved language.
 *
 * Backed by Compose state: any composable that calls [tr] subscribes to it and therefore
 * recomposes immediately when the user switches language in Settings. Non-composable code
 * (ViewModels, toasts, transfer notifications) reads it through [tr] as well.
 */
object CurrentLanguage {
    var code: String by mutableStateOf(AppLanguage.PERSIAN)
        private set

    val isEnglish: Boolean get() = code == AppLanguage.ENGLISH

    fun set(language: String) {
        code = if (language == AppLanguage.ENGLISH) AppLanguage.ENGLISH else AppLanguage.PERSIAN
    }

    /** Resolve [setting] against the device language and apply it. */
    fun apply(setting: String, systemLanguage: String = Locale.getDefault().language) {
        set(AppLanguage.resolve(setting, systemLanguage))
    }
}

/** Picks the English text in English mode and the Persian text otherwise. */
fun tr(en: String, fa: String): String = if (CurrentLanguage.isEnglish) en else fa

/** Formats a number using Western digits in English mode and Persian digits in Persian mode. */
fun trNumber(value: Int): String =
    if (CurrentLanguage.isEnglish) value.toString() else toPersianDigits(value.toString())

/** Formats a number using Western digits in English mode and Persian digits in Persian mode. */
fun trNumber(value: Long): String =
    if (CurrentLanguage.isEnglish) value.toString() else toPersianDigits(value.toString())

private val PERSIAN_DIGITS = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

private fun toPersianDigits(text: String): String =
    buildString(text.length) {
        for (ch in text) append(if (ch in '0'..'9') PERSIAN_DIGITS[ch - '0'] else ch)
    }

/** Language names follow the current UI language so English mode has no Persian labels. */
fun languageLabel(setting: String): String = when (setting) {
    AppLanguage.PERSIAN -> tr("Persian", "فارسی")
    AppLanguage.ENGLISH -> tr("English", "انگلیسی")
    else -> tr("System", "سیستم")
}
