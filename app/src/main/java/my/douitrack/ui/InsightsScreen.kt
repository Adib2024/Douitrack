package my.douitrack.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingFlat
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import my.douitrack.parser.Categories
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(contentPadding: PaddingValues, onOpenTxn: (TxnRow) -> Unit, onOpenWeek: () -> Unit = {}, onOpenReport: (YearMonth) -> Unit = {}) {
    val thisMonth = YearMonth.from(today())
    var month by remember { mutableStateOf(thisMonth) }
    val initialBudget = AppModel.summary.value?.totalBudget ?: Categories.BUDGETS.values.sum()
    var data by remember {
        mutableStateOf(MonthRepo.cached(thisMonth)?.let { buildInsights(thisMonth, it, MonthRepo.cached(thisMonth.minusMonths(1)), initialBudget) })
    }
    var pulling by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<LocalDate?>(today()) }
    val version by AppModel.version.collectAsState()
    val summary by AppModel.summary.collectAsState()
    val budget = summary?.totalBudget ?: Categories.BUDGETS.values.sum()

    LaunchedEffect(month, reload, version, budget) {
        // Saved copy first (instant), then both months fetched at the same time.
        data = MonthRepo.cached(month)?.let { buildInsights(month, it, MonthRepo.cached(month.minusMonths(1)), budget) }
        loading = true
        try {
            coroutineScope {
                val cur = async { loadMonth(month) }
                val prev = async { runCatching { loadMonth(month.minusMonths(1)) }.getOrNull() }
                data = buildInsights(month, cur.await(), prev.await(), budget)
            }
            error = null
        } catch (e: Exception) { if (data == null) error = friendlyError(e) }
        loading = false; pulling = false
    }

    PullToRefreshBox(isRefreshing = pulling, onRefresh = { pulling = true; reload++ }, modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Insights", "Analisis"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { month = month.minusMonths(1); selected = null }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Previous month", "Bulan lepas")) }
                    Text(monthLabel(month), style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { month = month.plusMonths(1); selected = if (month == thisMonth) today() else null }, enabled = month < thisMonth) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Next month", "Bulan depan"))
                    }
                }
            }
            error?.let { e -> item { Banner(Icons.Rounded.CloudOff, e, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant) } }

            val d = data
            if (d == null) {
                item { if (loading) SurfaceCard { SkeletonRows(5) } else EmptyState(Icons.Rounded.Insights, tr("No insights yet", "Belum ada analisis"), tr("Pull down to refresh once you're online.", "Tarik ke bawah untuk muat semula bila ada internet.")) }
                return@LazyColumn
            }

            // ── Headline figures
            item { Headline(d) }
            item {
                SurfaceCard(Modifier.padding(top = 10.dp), onClick = onOpenWeek) {
                    SettingsRow(Icons.Rounded.DateRange, tr("This week", "Minggu ini"), tr("Week so far vs last week, day by day", "Minggu ini berbanding minggu lepas"), onClick = onOpenWeek)
                }
            }
            item {
                val rm2 = if (month == thisMonth) month.minusMonths(1) else month
                ReportEntry(rm2) { onOpenReport(rm2) }
            }

            // ── Calendar
            item { SectionHeader(tr("Every day", "Setiap hari")) }
            item {
                SurfaceCard { Column(Modifier.padding(16.dp)) { CalendarHeatmap(d, selected) { selected = it } } }
            }

            // ── Selected day detail (doubles as the table view for the charts)
            item {
                val day = d.days.firstOrNull { it.date == selected }
                AnimatedContent(day, label = "day") { sd ->
                    if (sd != null) DayCard(sd, d.dailyBudget, onOpenTxn)
                }
            }

            // ── Bars
            item { SectionHeader(tr("Daily spending", "Belanja harian")) }
            item { SurfaceCard { Column(Modifier.padding(16.dp)) { DailyBars(d, selected) { selected = it } } } }

            // ── Where it went
            item { SectionHeader(tr("Where it went", "Ke mana duit pergi")) }
            item { SurfaceCard { WhereItWent(d) } }

            // ── Top merchants
            if (d.merchants.isNotEmpty()) {
                item { SectionHeader(tr("Top places", "Tempat utama")) }
                item { SurfaceCard { TopMerchants(d) } }
            }
        }
    }
}

@Composable
private fun Headline(d: InsightsData) {
    val sem = LocalSemantic.current
    val current = d.month == YearMonth.from(today())
    val s = AppModel.summary.collectAsState().value
    val inc = s?.income?.takeIf { it > 0 && current }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
    val white = androidx.compose.ui.graphics.Color.White
    val teal = androidx.compose.ui.graphics.Color(0xFF5EEAD4)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.fillMaxWidth().clip(shape).background(my.douitrack.ui.theme.Brand.HeroGradient)
            .border(1.dp, white.copy(alpha = 0.08f), shape).padding(22.dp)) {
            Text((if (current) tr("Spent so far", "Dibelanja setakat ini") else tr("Spent in", "Dibelanja pada") + " " + monthLabel(d.month)).uppercase(),
                style = MaterialTheme.typography.labelMedium, color = teal)
            Spacer(Modifier.height(8.dp))
            Text(rm(d.total), style = Money.Hero, color = white)
            val last = d.lastMonthSamePoint
            Spacer(Modifier.height(10.dp))
            if (last != null && last > 0) {
                val diff = d.total - last
                val (icon, tint, text) = when {
                    kotlin.math.abs(diff) < 0.5 -> Triple(Icons.AutoMirrored.Rounded.TrendingFlat, white.copy(alpha = 0.8f),
                        tr("Same as this point last month", "Sama seperti bulan lepas"))
                    diff < 0 -> Triple(Icons.AutoMirrored.Rounded.TrendingDown, teal,
                        tr("${rm(-diff)} less than this point last month", "${rm(-diff)} kurang berbanding bulan lepas"))
                    else -> Triple(Icons.AutoMirrored.Rounded.TrendingUp, androidx.compose.ui.graphics.Color(0xFFF87171),
                        tr("${rm(diff)} more than this point last month", "${rm(diff)} lebih berbanding bulan lepas"))
                }
                Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(CircleShape).background(white.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(text, style = MaterialTheme.typography.labelMedium, color = white.copy(alpha = 0.9f))
                }
            } else {
                Text(tr("Comparison with last month starts next month", "Perbandingan dengan bulan lepas bermula bulan depan"),
                    style = MaterialTheme.typography.bodySmall, color = white.copy(alpha = 0.65f))
            }
            if (inc != null) {
                val saved = inc - d.total
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(white.copy(alpha = 0.12f)))
                Spacer(Modifier.height(14.dp))
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(if (s.incomeTotal > 0) tr("Income", "Pendapatan") else tr("Expected income", "Jangkaan pendapatan"),
                            style = MaterialTheme.typography.labelMedium, color = white.copy(alpha = 0.65f))
                        Text(rm(inc), style = Money.Medium, color = white)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (saved >= 0) tr("Left over · ${(saved / inc * 100).toInt()}%", "Baki · ${(saved / inc * 100).toInt()}%")
                            else tr("Over income", "Melebihi pendapatan"), style = MaterialTheme.typography.labelMedium, color = white.copy(alpha = 0.65f))
                        Text(rm(kotlin.math.abs(saved)), style = Money.Medium, color = if (saved >= 0) teal else androidx.compose.ui.graphics.Color(0xFFF87171))
                    }
                }
            }
        }
        // Three small figures in one card, split by hairlines.
        SurfaceCard {
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                MiniStat(tr("Daily average", "Purata harian"), rm(d.average), tr("budget ${rm(d.dailyBudget)}", "bajet ${rm(d.dailyBudget)}"), Modifier.weight(1f))
                Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 14.dp).background(sem.hairline))
                MiniStat(tr("Highest day", "Hari tertinggi"), d.highest?.let { rm(it.total) } ?: "—",
                    d.highest?.let { dayLabel(it.date.toString()) } ?: tr("no spending yet", "belum ada belanja"), Modifier.weight(1f))
                Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 14.dp).background(sem.hairline))
                MiniStat(tr("Under budget", "Bawah bajet"), if (current) countOf(d.streakUnder, "day", "hari") else "—",
                    if (current) tr("in a row", "berturut-turut") else tr("this month", "bulan ini"), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, sub: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, style = Money.Medium, maxLines = 1)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DayCard(day: DayStat, dailyBudget: Double, onOpenTxn: (TxnRow) -> Unit) {
    val sem = LocalSemantic.current
    SurfaceCard(Modifier.padding(top = 10.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(dayLabel(day.date.toString()), style = MaterialTheme.typography.titleSmall)
                Text(countOf(day.txns.size, "payment", "bayaran"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(rm(day.total), style = Money.Medium)
                val left = dailyBudget - day.total
                Text(if (left >= 0) tr("${rm(left)} under", "${rm(left)} bawah bajet") else tr("${rm(-left)} over", "${rm(-left)} lebih bajet"),
                    style = MaterialTheme.typography.labelSmall, color = if (left >= 0) sem.success else MaterialTheme.colorScheme.error)
            }
        }
        if (day.txns.isNotEmpty()) {
            HorizontalDivider(color = LocalSemantic.current.hairline)
            day.txns.forEach { t -> TxnListItem(t, onClick = { onOpenTxn(t) }) }
        }
    }
}

/** Ranked part-to-whole: one hue for the bars; identity comes from the icon + name beside each. */
@Composable
private fun WhereItWent(d: InsightsData) {
    if (d.byCategory.isEmpty()) {
        Text(tr("Nothing counted yet this month.", "Belum ada belanja bulan ini."), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp)); return
    }
    val total = d.byCategory.sumOf { it.second }
    val max = d.byCategory.first().second
    val shown = if (d.byCategory.size > 6) d.byCategory.take(5) + (tr("Other", "Lain-lain") to d.byCategory.drop(5).sumOf { it.second }) else d.byCategory
    shown.forEachIndexed { i, (cat, amt) ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(categoryVisual(cat), size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(cat, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(rm(amt), style = Money.Small)
                    Text("  ${(amt / total * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((amt / max).toFloat().coerceIn(0.02f, 1f)).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        if (i < shown.lastIndex) HorizontalDivider(Modifier.padding(start = 64.dp), color = LocalSemantic.current.hairline)
    }
}

@Composable
private fun TopMerchants(d: InsightsData) {
    d.merchants.forEachIndexed { i, m ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(20.dp))
            IconBadge(categoryVisual(m.category), size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(countOf(m.visits, "visit", "kali") + " · ${m.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(rm(m.total), style = Money.Small)
        }
        if (i < d.merchants.lastIndex) HorizontalDivider(Modifier.padding(start = 84.dp), color = LocalSemantic.current.hairline)
    }
}

