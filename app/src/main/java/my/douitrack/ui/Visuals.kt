package my.douitrack.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Toll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import my.douitrack.parser.Categories

data class Visual(val icon: ImageVector, val color: Color)

private val categoryVisuals = mapOf(
    Categories.FOOD_MEALS to Visual(Icons.Rounded.Restaurant, Color(0xFFF97316)),
    Categories.FOOD_COFFEE to Visual(Icons.Rounded.LocalCafe, Color(0xFFB45309)),
    Categories.GROCERIES to Visual(Icons.Rounded.ShoppingCart, Color(0xFF16A34A)),
    Categories.FUEL to Visual(Icons.Rounded.LocalGasStation, Color(0xFFDC2626)),
    Categories.TOLL to Visual(Icons.Rounded.Toll, Color(0xFF7C3AED)),
    Categories.PARKING to Visual(Icons.Rounded.LocalParking, Color(0xFF2563EB)),
    Categories.SUBS to Visual(Icons.Rounded.Subscriptions, Color(0xFFDB2777)),
    Categories.BILLS to Visual(Icons.AutoMirrored.Rounded.ReceiptLong, Color(0xFF0891B2)),
    Categories.SHOPPING to Visual(Icons.Rounded.ShoppingBag, Color(0xFF9333EA)),
    Categories.MISC to Visual(Icons.Rounded.MoreHoriz, Color(0xFF64748B)),
    Categories.UNVERIFIED to Visual(Icons.AutoMirrored.Rounded.HelpOutline, Color(0xFFD97706)),
    Categories.CAR to Visual(Icons.Rounded.DirectionsCar, Color(0xFF475569)),
    Categories.MEDICAL to Visual(Icons.Rounded.MedicalServices, Color(0xFFE11D48)),
    Categories.TRAVEL to Visual(Icons.Rounded.Flight, Color(0xFF0EA5E9)),
    Categories.RENT to Visual(Icons.Rounded.Home, Color(0xFF8B5CF6)),
    Categories.TRANSFER_OWN to Visual(Icons.Rounded.SwapHoriz, Color(0xFF0F766E)),
    Categories.INVESTMENT to Visual(Icons.AutoMirrored.Rounded.ShowChart, Color(0xFF059669)),
    Categories.INCOME to Visual(Icons.Rounded.Payments, Color(0xFF059669)),
)

private val lineVisuals = mapOf(
    "Makan" to Visual(Icons.Rounded.Restaurant, Color(0xFFF97316)),
    "Minyak & tol" to Visual(Icons.Rounded.LocalGasStation, Color(0xFFDC2626)),
    "Bil & langganan" to Visual(Icons.AutoMirrored.Rounded.ReceiptLong, Color(0xFF0891B2)),
    "Lain-lain" to Visual(Icons.Rounded.ShoppingBag, Color(0xFF9333EA)),
    "Kereta & kesihatan" to Visual(Icons.Rounded.DirectionsCar, Color(0xFFE11D48)),
)

/** Custom categories/lines get a tag icon in one of a few calm hues, stable per name. */
private val customHues = listOf(Color(0xFF0F766E), Color(0xFF2563EB), Color(0xFF9333EA), Color(0xFFDB2777), Color(0xFFD97706), Color(0xFF0891B2))
private fun customVisual(name: String) = Visual(Icons.AutoMirrored.Rounded.Label, customHues[Math.floorMod(name.lowercase().hashCode(), customHues.size)])

fun categoryVisual(category: String): Visual = categoryVisuals[category] ?: customVisual(category)
fun lineVisual(line: String): Visual = lineVisuals[line] ?: customVisual(line)

/** Rounded square with a soft top-to-bottom gradient and a white glyph — friendly, like iOS / Revolut. */
@Composable
fun IconBadge(v: Visual, size: Dp = 40.dp, modifier: Modifier = Modifier) = GlyphTile(v.icon, v.color, size, modifier)

@Composable
fun GlyphTile(icon: ImageVector, color: Color, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size * 0.32f)
    val top = lerp(color, Color.White, 0.22f)
    val bottom = lerp(color, Color.Black, 0.12f)
    Box(
        modifier.size(size).clip(shape).background(Brush.verticalGradient(listOf(top, bottom))),
        contentAlignment = Alignment.Center,
    ) {
        // Thin highlight along the top edge gives it a little depth.
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.18f), 0.45f to Color.Transparent)))
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.52f))
    }
}
