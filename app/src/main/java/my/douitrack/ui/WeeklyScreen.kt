package my.douitrack.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import my.douitrack.parser.Categories
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class WeekStats(
    val start: LocalDate, val days: List<Pair<LocalDate, Double>>, val total: Double, val lastWeek: Double?,
    val byLine: List<Pair<String, Double>>, val dailyBudget: Double,
) {
    val elapsed get() = days.count { !it.first.isAfter(today()) }
    val underDays get() = days.count { !it.first.isAfter(today()) && it.second <= dailyBudget }
    val biggest get() = days.maxByOrNull { it.second }?.takeIf { it.second > 0 }
}

fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** Spending for the Monday–Sunday week starting [start], compared with the week before. */
suspend fun loadWeek(start: LocalDate, monthlyBudget: Double): WeekStats {
    val prevStart = start.minusWeeks(1)
    val end = start.plusDays(6)
    val months = listOf(prevStart, start, end).map { YearMonth.from(it) }.distinct()
    val rows = months.flatMap { m -> runCatching { MonthRepo.fetch(m) }.getOrElse { MonthRepo.cached(m).orEmpty() } }
        .filter { it.counted && it.date <= today().toString() }
    fun inRange(r: TxnRow, a: LocalDate, b: LocalDate) = r.date >= a.toString() && r.date <= b.toString()
    val week = rows.filter { inRange(it, start, end) }
    val last = rows.filter { inRange(it, prevStart, start.minusDays(1)) }
    val days = (0..6).map { i -> start.plusDays(i.toLong()).let { d -> d to week.filter { it.date == d.toString() }.sumOf { it.amount } } }
    val byLine = week.groupBy { lineOf(it.category) ?: it.category }.map { (k, v) -> k to v.sumOf { it.amount } }
        .filter { it.second > 0 }.sortedByDescending { it.second }
    val dailyBudget = monthlyBudget / YearMonth.from(start).lengthOfMonth()
    return WeekStats(start, days, week.sumOf { it.amount }, last.sumOf { it.amount }.takeIf { months.isNotEmpty() }, byLine, dailyBudget)
}

private val rangeFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

@Composable
fun WeeklyScreen(contentPadding: PaddingValues, onBack: () -> Unit) {
    var start by remember { mutableStateOf(weekStart(today())) }
    var stats by remember { mutableStateOf<WeekStats?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    val budget = AppModel.summary.value?.totalBudget ?: Categories.BUDGETS.values.sum()
    LaunchedEffect(start) {
        stats = null
        try { stats = loadWeek(start, budget); err = null } catch (e: Exception) { err = friendlyError(e) }
    }
    val sem = LocalSemantic.current
    Column(Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubScreenHeader("Your week", onBack)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { start = start.minusWeeks(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous week") }
            Text("${start.format(rangeFmt)} – ${start.plusDays(6).format(rangeFmt)}", style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            IconButton(onClick = { start = start.plusWeeks(1) }, enabled = start < weekStart(today())) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next week") }
        }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val s = stats
        if (s == null) { if (err == null) SurfaceCard { SkeletonRows(4) }; return@Column }

        SurfaceCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column {
                    Text(rm(s.total), style = Money.Large.copy(fontSize = Money.Hero.fontSize * 0.8f))
                    s.lastWeek?.takeIf { it > 0 }?.let { last ->
                        val diff = s.total - last
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (diff <= 0) Icons.AutoMirrored.Rounded.TrendingDown else Icons.AutoMirrored.Rounded.TrendingUp, null,
                                tint = if (diff <= 0) sem.success else MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${rm(kotlin.math.abs(diff))} ${if (diff <= 0) "less" else "more"} than the week before (${(kotlin.math.abs(diff) / last * 100).toInt()}%)",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                WeekBars(s)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniTile("Under budget", "${s.underDays} of ${s.elapsed} days", Modifier.weight(1f))
                    MiniTile("Biggest day", s.biggest?.let { "${it.first.dayOfWeek.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }} · ${rmShort(it.second)}" } ?: "—", Modifier.weight(1f))
                    MiniTile("Per day", rm(if (s.elapsed > 0) s.total / s.elapsed else 0.0), Modifier.weight(1f))
                }
            }
        }
        if (s.byLine.isNotEmpty()) {
            SectionHeader("Where it went")
            SurfaceCard {
                val max = s.byLine.first().second
                s.byLine.forEachIndexed { i, (line, amt) ->
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(lineVisual(line), size = 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Box(Modifier.width(90.dp)) { BudgetBar(amt / max, height = 6.dp, progress = true) }
                        Spacer(Modifier.width(10.dp))
                        Text(rm(amt), style = Money.Small, modifier = Modifier.width(80.dp), textAlign = TextAlign.End)
                    }
                    if (i < s.byLine.lastIndex) HorizontalDivider(Modifier.padding(start = 60.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MiniTile(label: String, value: String, modifier: Modifier) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = Money.Small, maxLines = 1)
    }
}

/** Mon–Sun columns against the daily-budget line; over-budget days in the warning colour. */
@Composable
private fun WeekBars(s: WeekStats) {
    val sem = LocalSemantic.current
    val primary = MaterialTheme.colorScheme.primary
    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant
    val top = maxOf(s.days.maxOf { it.second }, s.dailyBudget) * 1.15
    val desc = s.days.joinToString { "${it.first.dayOfWeek.name.take(3)} ${rm(it.second)}" }
    Column {
        Box(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = "Daily spending: $desc; daily budget ${rm(s.dailyBudget)}" }) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                s.days.forEach { (d, v) ->
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                        if (v > 0) Box(Modifier.fillMaxWidth().fillMaxHeight((v / top).toFloat().coerceIn(0.02f, 1f))
                            .background(if (v > s.dailyBudget) sem.warning else primary, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                        else if (!d.isAfter(today())) Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.outlineVariant))
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                val y = size.height * (1 - (s.dailyBudget / top).toFloat())
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Text("Dashed line: your daily budget of ${rm(s.dailyBudget)} · amber = over it", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}
