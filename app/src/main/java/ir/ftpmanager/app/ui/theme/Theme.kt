package ir.ftpmanager.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Teal = Color(0xFF0EA5A5)
val TealDark = Color(0xFF0B8A8A)
val Blue = Color(0xFF2563EB)
val TealSoft = Color(0xFFD7F5F2)
val TealSoftDark = Color(0xFF10393B)

val BrandGradient = Brush.linearGradient(listOf(Color(0xFF0EA5A5), Color(0xFF2563EB)))
val HeaderGradientLight = Brush.verticalGradient(
    listOf(Color(0xFFDFF6F4), Color(0xFFEAF1FB), Color(0xFFF4F7FB))
)
val HeaderGradientDark = Brush.verticalGradient(
    listOf(Color(0xFF0F2A2E), Color(0xFF101D30), Color(0xFF0B1220))
)

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = TealSoft,
    onPrimaryContainer = Color(0xFF064E4E),
    secondary = Blue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE7FF),
    onSecondaryContainer = Color(0xFF12306B),
    tertiary = Color(0xFF7C3AED),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0F2138),
    surface = Color.White,
    onSurface = Color(0xFF0F2138),
    surfaceVariant = Color(0xFFEDF3F9),
    onSurfaceVariant = Color(0xFF51617A),
    outline = Color(0xFFBFD0E0),
    outlineVariant = Color(0xFFDDE7F1),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = TealSoftDark,
    onPrimaryContainer = Color(0xFF99F6E4),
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
fun FtpManagerTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        shapes = AppShapes,
        typography = AppTypography,
        content = content
    )
}
