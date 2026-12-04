package my.douitrack.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── Brand tokens ────────────────────────────────────────────────────────────
object Brand {
    val Teal900 = Color(0xFF042F2E)
    val Teal800 = Color(0xFF115E59)
    val Teal700 = Color(0xFF0F766E)
    val Teal400 = Color(0xFF2DD4BF)
    val Teal100 = Color(0xFFCCFBF1)
    val HeroGradient = Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF115E59), Color(0xFF134E4A)))
}

private val Light = lightColorScheme(
    primary = Brand.Teal700, onPrimary = Color.White,
    primaryContainer = Brand.Teal100, onPrimaryContainer = Brand.Teal900,
    secondary = Color(0xFF334155), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0), onSecondaryContainer = Color(0xFF0F172A),
    background = Color(0xFFF5F7F9), onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF5F7F9), onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEEF2F5), onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF1F4F7), surfaceContainerHighest = Color(0xFFE9EEF2),
    outline = Color(0xFFCBD5E1), outlineVariant = Color(0xFFE5EAF0),
    error = Color(0xFFDC2626), onError = Color.White, errorContainer = Color(0xFFFEE2E2), onErrorContainer = Color(0xFF7F1D1D),
)

private val Dark = darkColorScheme(
    primary = Brand.Teal400, onPrimary = Brand.Teal900,
    primaryContainer = Color(0xFF134E4A), onPrimaryContainer = Brand.Teal100,
    secondary = Color(0xFFCBD5E1), onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E293B), onSecondaryContainer = Color(0xFFE2E8F0),
    background = Color(0xFF0B1215), onBackground = Color(0xFFE6EDF0),
    surface = Color(0xFF0B1215), onSurface = Color(0xFFE6EDF0),
    surfaceVariant = Color(0xFF1B252A), onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF0E161A), surfaceContainerLow = Color(0xFF121B20),
    surfaceContainer = Color(0xFF141E23), surfaceContainerHigh = Color(0xFF1A252B), surfaceContainerHighest = Color(0xFF223038),
    outline = Color(0xFF3A4A52), outlineVariant = Color(0xFF243037),
    error = Color(0xFFF87171), onError = Color(0xFF450A0A), errorContainer = Color(0xFF3B1212), onErrorContainer = Color(0xFFFECACA),
)

/** Semantic colours Material doesn't have. */
@Immutable
data class Semantic(val success: Color, val warning: Color, val warningContainer: Color, val card: Color)

val LocalSemantic = staticCompositionLocalOf {
    Semantic(Color(0xFF059669), Color(0xFFD97706), Color(0xFFFEF3C7), Color.White)
}

private val base = Typography()
private val Type = Typography(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

/** Tabular figures so amounts line up and don't jitter while counting. */
object Money {
    val Hero = TextStyle(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, fontFeatureSettings = "tnum")
    val Large = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val Medium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val Small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** true when the app is drawn dark (from the Appearance setting, or the phone's). */
val LocalDark = staticCompositionLocalOf { false }

/** mode: "system" (follow the phone), "light" or "dark". */
@Composable
fun DouitrackTheme(mode: String = "system", content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val semantic = if (dark) Semantic(Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFF3A2A0A), Color(0xFF141E23))
    else Semantic(Color(0xFF059669), Color(0xFFD97706), Color(0xFFFEF3C7), Color.White)
    CompositionLocalProvider(LocalSemantic provides semantic, LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, shapes = AppShapes, content = content)
    }
}
