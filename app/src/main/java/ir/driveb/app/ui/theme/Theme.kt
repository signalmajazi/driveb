package ir.driveb.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Selectable accent colour palettes (تنظیمات ← ظاهر برنامه). */
@Immutable
data class DriveBPalette(
    val key: String,
    /** Persian palette name. */
    val label: String,
    /** English palette name. */
    val labelEn: String,
    val primary: Color,
    val primaryDark: Color,
    val primaryBright: Color,
    val soft: Color,
    val softDark: Color,
    val secondary: Color,
    val gradientStart: Color,
    val gradientEnd: Color
)

val AccentPalettes = listOf(
    DriveBPalette(
        key = "blue",
        label = "آبی",
        labelEn = "Blue",
        primary = Color(0xFF1455E7),
        primaryDark = Color(0xFF0F43BC),
        primaryBright = Color(0xFF6FA6FF),
        soft = Color(0xFFDCE8FF),
        softDark = Color(0xFF132C5C),
        secondary = Color(0xFF0EA5A5),
        gradientStart = Color(0xFF2E74F5),
        gradientEnd = Color(0xFF1046CC)
    ),
    DriveBPalette(
        key = "teal",
        label = "فیروزه‌ای",
        labelEn = "Teal",
        primary = Color(0xFF12A594),
        primaryDark = Color(0xFF0C8A7C),
        primaryBright = Color(0xFF2DD4BF),
        soft = Color(0xFFDDF4F0),
        softDark = Color(0xFF10393B),
        secondary = Color(0xFF2176E0),
        gradientStart = Color(0xFF16A79B),
        gradientEnd = Color(0xFF2176E0)
    ),
    DriveBPalette(
        key = "violet",
        label = "بنفش",
        labelEn = "Violet",
        primary = Color(0xFF7C3AED),
        primaryDark = Color(0xFF6225C9),
        primaryBright = Color(0xFFA78BFA),
        soft = Color(0xFFEBE2FF),
        softDark = Color(0xFF2A1A4A),
        secondary = Color(0xFF0EA5A5),
        gradientStart = Color(0xFF8B5CF6),
        gradientEnd = Color(0xFF5B21B6)
    ),
    DriveBPalette(
        key = "green",
        label = "سبز",
        labelEn = "Green",
        primary = Color(0xFF0E9F62),
        primaryDark = Color(0xFF0A7D4C),
        primaryBright = Color(0xFF4ADE9B),
        soft = Color(0xFFDDF6E8),
        softDark = Color(0xFF10351F),
        secondary = Color(0xFF2176E0),
        gradientStart = Color(0xFF22B36B),
        gradientEnd = Color(0xFF0E7C52)
    )
)

fun paletteFor(key: String): DriveBPalette =
    AccentPalettes.firstOrNull { it.key == key } ?: AccentPalettes.first()

val LocalPalette = staticCompositionLocalOf { AccentPalettes.first() }

/** Accent-aware colour shortcuts used across the UI. */
val Teal: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.primary

val TealDark: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.primaryDark

val TealSoft: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.soft

val BrandGradient: Brush
    @Composable get() = Brush.linearGradient(
        listOf(LocalPalette.current.gradientStart, LocalPalette.current.gradientEnd)
    )

val HeaderGradientLight: Brush
    @Composable get() = Brush.verticalGradient(
        listOf(LocalPalette.current.soft, Color(0xFFECF2FB), Color(0xFFF4F7FC))
    )

val HeaderGradientDark: Brush
    @Composable get() = Brush.verticalGradient(
        listOf(LocalPalette.current.softDark, Color(0xFF101D30), Color(0xFF0B1220))
    )

val MintCard = Color(0xFFF4F8FC)
val Blue = Color(0xFF2176E0)

private fun lightScheme(palette: DriveBPalette) = lightColorScheme(
    primary = palette.primary,
    onPrimary = Color.White,
    primaryContainer = palette.soft,
    onPrimaryContainer = palette.primaryDark,
    secondary = palette.secondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE7FF),
    onSecondaryContainer = Color(0xFF12306B),
    tertiary = Color(0xFF7C3AED),
    background = Color(0xFFF0F4FA),
    onBackground = Color(0xFF122033),
    surface = Color.White,
    onSurface = Color(0xFF122033),
    surfaceVariant = Color(0xFFF1F5FA),
    onSurfaceVariant = Color(0xFF5B6B82),
    outline = Color(0xFFC8D6E5),
    outlineVariant = Color(0xFFE3EAF2),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private fun darkScheme(palette: DriveBPalette) = darkColorScheme(
    primary = palette.primaryBright,
    onPrimary = Color(0xFF042F2E),
    primaryContainer = palette.softDark,
    onPrimaryContainer = palette.soft,
    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF0B1F45),
    secondaryContainer = Color(0xFF1B2F55),
    onSecondaryContainer = Color(0xFFBFDBFE),
    tertiary = Color(0xFFA78BFA),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFE6EEF8),
    surface = Color(0xFF121C2E),
    onSurface = Color(0xFFE6EEF8),
    surfaceVariant = Color(0xFF1B2940),
    onSurfaceVariant = Color(0xFF9FB3CC),
    outline = Color(0xFF33455F),
    outlineVariant = Color(0xFF22324A),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF3B1515),
    onErrorContainer = Color(0xFFFECACA)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp)
)

@Composable
fun DriveBTheme(
    darkTheme: Boolean = androidx.compose.foundation.isSystemInDarkTheme(),
    accentKey: String = "blue",
    content: @Composable () -> Unit
) {
    val palette = remember(accentKey) { paletteFor(accentKey) }
    val colors = remember(palette, darkTheme) {
        if (darkTheme) darkScheme(palette) else lightScheme(palette)
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(
            colorScheme = colors,
            shapes = AppShapes,
            typography = AppTypography,
            content = content
        )
    }
}
