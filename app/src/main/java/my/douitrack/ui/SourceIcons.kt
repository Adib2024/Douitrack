package my.douitrack.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import my.douitrack.Graph
import my.douitrack.parser.Bank
import java.util.concurrent.ConcurrentHashMap

/** Which installed app a transaction's source ("MAE QR", "Maybank CC", "Setel"…) came from, and its icon. */
object SourceIcons {
    private val cache = ConcurrentHashMap<String, Any>()  // source -> ImageBitmap, or NONE
    private val NONE = Any()

    private fun banksFor(source: String): List<Bank> {
        val s = source.lowercase()
        return when {
            s.startsWith("mae") || s.contains("maybank") || s == "m2u" -> listOf(Bank.MAE, Bank.MAYBANK)
            s.startsWith("pb") -> listOf(Bank.PBB)
            s.contains("touch") || s == "tng" -> listOf(Bank.TNG)
            s.contains("setel") -> listOf(Bank.SETEL)
            s.contains("gxbank") -> listOf(Bank.GXBANK)
            s.contains("samsung") -> listOf(Bank.SAMSUNG_WALLET)
            s.contains("shopee") -> listOf(Bank.SHOPEE)
            s.contains("grab") -> listOf(Bank.GRAB)
            else -> emptyList()
        }
    }

    fun packageFor(source: String): String? {
        val apps = Graph.prefs.sources.filter { it.enabled }
        val banks = banksFor(source)
        return banks.firstNotNullOfOrNull { b -> apps.firstOrNull { it.bank == b }?.packageName }
            ?: apps.firstOrNull { it.label?.equals(source, true) == true }?.packageName
    }

    fun icon(ctx: Context, source: String): ImageBitmap? {
        cache[source]?.let { return it as? ImageBitmap }
        val px = (32 * ctx.resources.displayMetrics.density).toInt()
        val bmp = packageFor(source)?.let { pkg ->
            runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap() }.getOrNull()
        }
        cache[source] = bmp ?: NONE
        return bmp
    }

    fun clear() = cache.clear()
}

/** Small chip with the paying app's icon + the source name, e.g. [MAE] MAE QR. */
@Composable
fun SourceChip(source: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val icon = remember(source) { SourceIcons.icon(ctx, source) }
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .height(20.dp).padding(start = if (icon != null) 3.dp else 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Image(icon, null, Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)))
        Text(source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
