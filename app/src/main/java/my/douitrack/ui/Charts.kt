package my.douitrack.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.douitrack.ui.theme.LocalSemantic
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Sequential teal ramp for "how much was spent that day" — one hue, light→dark (dark mode: dark→light).
 * Both ramps validated with the dataviz validator (--ordinal) against the card surface:
 * light #14B8A6 → #134E4A (light end 2.49:1 vs white); dark #115E59 → #99F6E4 (2.23:1 vs #141E23).
 */
@Composable
fun heatRamp(): List<Color> = if (my.douitrack.ui.theme.LocalDark.current)
    listOf(Color(0xFF115E59), Color(0xFF0D9488), Color(0xFF2DD4BF), Color(0xFF99F6E4))
else listOf(Color(0xFF14B8A6), Color(0xFF0D9488), Color(0xFF0F766E), Color(0xFF134E4A))

/** Text inside a filled cell: white or near-black by the fill's luminance (never the data colour). */
private fun inkOn(fill: Color) = if (fill.luminance() > 0.18f) Color(0xFF0B1215) else Color.White

// ── Calendar heatmap ───────────────────────────────────────────────────────
@Composable
fun CalendarHeatmap(data: InsightsData, selected: LocalDate?, onSelect: (LocalDate) -> Unit) {
    val ramp = heatRamp()
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val first = data.month.atDay(1)
    val lead = (first.dayOfWeek.value - DayOfWeek.MONDAY.value) // Monday-first week
    val cells: List<DayStat?> = List(lead) { null } + data.days
    val weeks = cells.chunked(7)
    val t = today()

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Spacer(Modifier.height(6.dp))
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0 until 7).forEach { i ->
                    val d = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(vertical = 2.dp)) {
                        if (d != null) {
                            val bucket = heatBucket(d.total, data.dailyBudget)
                            val fill = when {
                                d.future -> Color.Transparent
                                bucket == 0 -> empty
                                else -> ramp[bucket - 1]
                            }
                            val isSel = d.date == selected
                            val shape = RoundedCornerShape(8.dp)
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(fill)
                                    .let {
                                        when {
                                            isSel -> it.border(2.dp, MaterialTheme.colorScheme.onSurface, shape)
                                            d.date == t -> it.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
                                            d.future -> it.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                                            else -> it
                                        }
                                    }
                                    .clickable(enabled = !d.future) { onSelect(d.date) }
                                    .semantics { contentDescription = "${d.date.dayOfMonth}: ${rm(d.total)}" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${d.date.dayOfMonth}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (d.date == t) FontWeight.Bold else FontWeight.Medium,
                                    color = when {
                                        d.future -> MaterialTheme.colorScheme.outline
                                        bucket == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                        else -> inkOn(fill)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        // Scale legend — sequential encodings always carry one.
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Less", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            (listOf(empty) + ramp).forEach { c ->
                Box(Modifier.padding(horizontal = 2.dp).size(14.dp).clip(RoundedCornerShape(4.dp)).background(c))
            }
            Spacer(Modifier.width(6.dp))
            Text("More", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("Darkest = over your daily budget of ${rm(data.dailyBudget)}", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

// ── Daily bar chart ────────────────────────────────────────────────────────
private fun niceStep(max: Double): Double {
    val raw = max / 3
    return listOf(5.0, 10.0, 20.0, 25.0, 50.0, 100.0, 200.0, 250.0, 500.0, 1000.0, 2000.0, 5000.0).firstOrNull { it >= raw } ?: 10000.0
}

/**
 * One column per day. Single series (no legend box — the section title names it);
 * daily budget as a labelled dashed reference line; over-budget days in the warning colour
 * (explained by the key under the chart). Tap a column to select that day.
 */
@Composable
fun DailyBars(data: InsightsData, selected: LocalDate?, onSelect: (LocalDate) -> Unit) {
    val measurer = rememberTextMeasurer()
    val cs = MaterialTheme.colorScheme
    val sem = LocalSemantic.current
    val bar = cs.primary
    val over = sem.warning
    val grid = cs.outlineVariant
    val card = sem.card
    val axisText = TextStyle(fontSize = 10.sp, color = cs.onSurfaceVariant, fontFeatureSettings = "tnum")
    val refText = TextStyle(fontSize = 10.sp, color = cs.onSurfaceVariant, fontWeight = FontWeight.Medium)
    val valueText = TextStyle(fontSize = 11.sp, color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val days = data.days
    val maxVal = maxOf(days.maxOfOrNull { it.total } ?: 0.0, data.dailyBudget) * 1.15
    val step = niceStep(maxVal)
    val top = kotlin.math.ceil(maxVal / step) * step
    val sel = days.firstOrNull { it.date == selected }
    val summary = "Daily spending, ${days.count { !it.future && it.total > data.dailyBudget }} days over ${rm(data.dailyBudget)}"

    Canvas(
        Modifier.fillMaxWidth().height(200.dp)
            .semantics { contentDescription = summary }
            .pointerInput(days) {
                detectTapGestures { p ->
                    val left = 34.dp.toPx()
                    val slot = (size.width - left) / days.size
                    val i = ((p.x - left) / slot).toInt()
                    days.getOrNull(i)?.takeIf { !it.future }?.let { onSelect(it.date) }
                }
            }
    ) {
        val left = 34.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        val topPad = 18.dp.toPx()
        val plotH = bottom - topPad
        fun y(v: Double) = (bottom - (v / top) * plotH).toFloat()

        // Recessive hairline grid + clean ticks
        var v = 0.0
        while (v <= top + 0.001) {
            val yy = y(v)
            drawLine(grid, Offset(left, yy), Offset(size.width, yy), strokeWidth = 1.dp.toPx())
            val label = if (v >= 1000) "${(v / 1000).toInt()}K" else "${v.toInt()}"
            val m = measurer.measure(label, axisText)
            drawText(m, topLeft = Offset(left - m.size.width - 6.dp.toPx(), yy - m.size.height / 2))
            v += step
        }

        val slot = (size.width - left) / days.size
        val w = minOf(slot - 2.dp.toPx(), 24.dp.toPx()).coerceAtLeast(2.dp.toPx()) // ≥2dp surface gap between columns
        val r = minOf(4.dp.toPx(), w / 2)
        days.forEachIndexed { i, d ->
            val x = left + i * slot + (slot - w) / 2
            if (!d.future && d.total > 0) {
                val yy = y(d.total)
                val color = (if (d.total > data.dailyBudget) over else bar)
                    .copy(alpha = if (sel == null || sel.date == d.date) 1f else 0.4f)
                val path = Path().apply {
                    addRoundRect(RoundRect(Rect(x, yy, x + w, bottom), topLeft = CornerRadius(r), topRight = CornerRadius(r)))
                }
                drawPath(path, color)
            }
            // Selective x labels: 1, 8, 15, 22, 29
            if (d.date.dayOfMonth % 7 == 1) {
                val m = measurer.measure("${d.date.dayOfMonth}", axisText)
                drawText(m, topLeft = Offset(left + i * slot + slot / 2 - m.size.width / 2, bottom + 4.dp.toPx()))
            }
        }

        // Daily budget reference line (dashed = a target, not a gridline)
        val by = y(data.dailyBudget)
        drawLine(cs.onSurfaceVariant, Offset(left, by), Offset(size.width, by), strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
        val refM = measurer.measure("Daily budget ${rm(data.dailyBudget)}", refText)
        val refPos = Offset(size.width - refM.size.width, by - refM.size.height - 2.dp.toPx())
        // Card-coloured backing so the label stays readable over tall bars.
        drawRoundRect(card, Offset(refPos.x - 4.dp.toPx(), refPos.y), Size(refM.size.width + 4.dp.toPx(), refM.size.height.toFloat()), CornerRadius(4.dp.toPx()))
        drawText(refM, topLeft = refPos)

        // Label only the selected column
        if (sel != null && sel.total > 0) {
            val i = days.indexOf(sel)
            val m = measurer.measure(rm(sel.total), valueText)
            val cx = left + i * slot + slot / 2
            val lx = (cx - m.size.width / 2).coerceIn(left, size.width - m.size.width)
            drawText(m, topLeft = Offset(lx, (y(sel.total) - m.size.height - 4.dp.toPx()).coerceAtLeast(0f)))
        }
    }
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(bar))
        Text("  Within budget", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(over))
        Text("  Over daily budget", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
}

