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
// Clean & premium: neutral greys, one accent (teal), hairline borders, an ink hero card.
object Brand {
    val Teal900 = Color(0xFF042F2E)
    val Teal800 = Color(0xFF115E59)
    val Teal700 = Color(0xFF0F766E)
    val Teal400 = Color(0xFF2DD4BF)
    val Teal100 = Color(0xFFCCFBF1)
    /** The dark "card" behind the big numbers — like a premium bank card, in both themes. */
    val HeroGradient = Brush.linearGradient(listOf(Color(0xFF1F1F23), Color(0xFF111113), Color(0xFF0B0B0C)))
}

private val Light = lightColorScheme(
    primary = Brand.Teal700, onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F4F2), onPrimaryContainer = Brand.Teal900,
    secondary = Color(0xFF3F3F46), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDEDEF), onSecondaryContainer = Color(0xFF18181B),
    background = Color(0xFFF7F7F8), onBackground = Color(0xFF111113),
    surface = Color(0xFFF7F7F8), onSurface = Color(0xFF111113),
    surfaceVariant = Color(0xFFEFEFF1), onSurfaceVariant = Color(0xFF71717A),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF2F2F4), surfaceContainerHighest = Color(0xFFE8E8EB),
    outline = Color(0xFFD4D4D8), outlineVariant = Color(0xFFEAEAEC),
    error = Color(0xFFDC2626), onError = Color.White, errorContainer = Color(0xFFFDECEC), onErrorContainer = Color(0xFF7F1D1D),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF5EEAD4), onPrimary = Brand.Teal900,
    primaryContainer = Color(0xFF12302D), onPrimaryContainer = Brand.Teal100,
    secondary = Color(0xFFD4D4D8), onSecondary = Color(0xFF111113),
    secondaryContainer = Color(0xFF232326), onSecondaryContainer = Color(0xFFE4E4E7),
    background = Color(0xFF0A0A0B), onBackground = Color(0xFFEDEDEF),
    surface = Color(0xFF0A0A0B), onSurface = Color(0xFFEDEDEF),
    surfaceVariant = Color(0xFF1C1C1F), onSurfaceVariant = Color(0xFF9F9FA8),
    surfaceContainerLowest = Color(0xFF0E0E10), surfaceContainerLow = Color(0xFF131315),
    surfaceContainer = Color(0xFF141416), surfaceContainerHigh = Color(0xFF1B1B1E), surfaceContainerHighest = Color(0xFF242427),
    outline = Color(0xFF3F3F46), outlineVariant = Color(0xFF232326),
    error = Color(0xFFF87171), onError = Color(0xFF450A0A), errorContainer = Color(0xFF2A1212), onErrorContainer = Color(0xFFFECACA),
)

/** Semantic colours Material doesn't have. */
@Immutable
data class Semantic(val success: Color, val warning: Color, val warningContainer: Color, val card: Color, val hairline: Color = Color(0xFFEAEAEC))

val LocalSemantic = staticCompositionLocalOf {
    Semantic(Color(0xFF059669), Color(0xFFD97706), Color(0xFFFEF3C7), Color.White)
}

private val base = Typography()
private val Type = Typography(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
    headlineMedium = base.headlineMedium.copy(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.8).sp),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = base.labelMedium.copy(letterSpacing = 0.3.sp),
    bodySmall = base.bodySmall.copy(letterSpacing = 0.1.sp),
)

/** Tabular figures so amounts line up and don't jitter while counting. */
object Money {
    val Hero = TextStyle(fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.5).sp, fontFeatureSettings = "tnum")
    val Large = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val Medium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val Small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** true when the app is drawn dark (from the Appearance setting, or the phone's). */
val LocalDark = staticCompositionLocalOf { false }

/** mode: "system" (follow the phone), "light" or "dark". */
@Composable
fun DouitrackTheme(mode: String = "system", content: @Composable () -> Unit) {
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val semantic = if (dark) Semantic(Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFF2E2410), Color(0xFF141416), Color(0xFF232326))
    else Semantic(Color(0xFF059669), Color(0xFFD97706), Color(0xFFFEF6E0), Color.White, Color(0xFFEAEAEC))
    CompositionLocalProvider(LocalSemantic provides semantic, LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, shapes = AppShapes, content = content)
    }
}
