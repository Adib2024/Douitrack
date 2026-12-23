package my.douitrack.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import my.douitrack.ui.theme.Brand
import my.douitrack.ui.theme.LocalSemantic
import my.douitrack.ui.theme.Money
import java.io.File
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// ── Monthly report ─────────────────────────────────────────────────────────

data class MonthReport(
    val month: YearMonth,
    val total: Double,
    val payments: Int,
    val previous: Double?,              // whole previous month; null when unknown
    val income: Double,
    val dailyAverage: Double,
    val byCategory: List<Pair<String, Double>>,
    val shops: List<MerchantStat>,
    val biggest: TxnRow?,
    val busiestDay: DayStat?,
) {
    val finished get() = month < YearMonth.from(today())
}

/** Pure: last month wrapped, from the month's rows (and the month before's, for the comparison). */
fun buildReport(month: YearMonth, rows: List<TxnRow>, previous: List<TxnRow>?): MonthReport {
    val ins = buildInsights(month, rows, null, 0.0)
    val counted = rows.filter { it.counted && it.amount > 0 && it.date <= today().toString() }
    return MonthReport(
        month = month,
        total = ins.total,
        payments = counted.size,
        previous = previous?.filter { it.counted }?.sumOf { it.amount },
        income = rows.filter { it.isIncome }.sumOf { it.amount },
        dailyAverage = ins.average,
        byCategory = ins.byCategory,
        shops = ins.merchants,
        biggest = counted.maxByOrNull { it.amount },
        busiestDay = ins.highest,
    )
}

fun monthName(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMMM", Lang.locale))

/** One line for the notification: "RM 120.00 less than October · Makan was most". */
fun reportBlurb(r: MonthReport): String = listOfNotNull(
    r.previous?.takeIf { it > 0 }?.let { p ->
        val d = r.total - p
        when {
            kotlin.math.abs(d) < 0.5 -> tr("same as ${monthName(r.month.minusMonths(1))}", "sama seperti ${monthName(r.month.minusMonths(1))}")
            d < 0 -> tr("${rm(-d)} less than ${monthName(r.month.minusMonths(1))}", "${rm(-d)} kurang dari ${monthName(r.month.minusMonths(1))}")
            else -> tr("${rm(d)} more than ${monthName(r.month.minusMonths(1))}", "${rm(d)} lebih dari ${monthName(r.month.minusMonths(1))}")
        }
    },
    r.byCategory.firstOrNull()?.let { tr("${it.first} was most", "paling banyak ${it.first}") },
    r.shops.firstOrNull()?.let { tr("top shop ${it.name}", "kedai utama ${it.name}") },
).joinToString(" · ")

@Composable
fun ReportScreen(contentPadding: PaddingValues, initial: YearMonth, onBack: () -> Unit, onOpenTxn: (TxnRow) -> Unit) {
    val thisMonth = YearMonth.from(today())
    var month by remember(initial) { mutableStateOf(initial) }
    var report by remember { mutableStateOf<MonthReport?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(month) {
        report = MonthRepo.cached(month)?.let { buildReport(month, it, MonthRepo.cached(month.minusMonths(1))) }
        try {
            coroutineScope {
                val cur = async { loadMonth(month) }
                val prev = async { runCatching { loadMonth(month.minusMonths(1)) }.getOrNull() }
                report = buildReport(month, cur.await(), prev.await())
            }
            error = null
        } catch (e: Exception) { if (report == null) error = friendlyError(e) }
    }

    LazyColumn(Modifier.fillMaxSize().padding(contentPadding), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SubScreenHeader(tr("Monthly report", "Laporan bulanan"), onBack) }
                IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, tr("Previous month", "Bulan lepas")) }
                IconButton(onClick = { month = month.plusMonths(1) }, enabled = month < thisMonth) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, tr("Next month", "Bulan depan")) }
            }
        }
        error?.let { e -> item { Banner(Icons.Rounded.CloudOff, e, MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant) } }
        val r = report
        if (r == null) {
            item { if (error == null) SurfaceCard { SkeletonRows(5) } }
            return@LazyColumn
        }
        item { ReportHero(r) }
        item {
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat(tr("Daily average", "Purata harian"), rm(r.dailyAverage), Modifier.weight(1f))
                Stat(tr("Busiest day", "Hari paling sibuk"), r.busiestDay?.let { rmShort(it.total) } ?: "—", Modifier.weight(1f),
                    r.busiestDay?.let { dayLabel(it.date.toString()) })
                Stat(if (r.income > 0) tr("Kept", "Baki simpan") else tr("Income", "Pendapatan"), if (r.income > 0) rmShort(r.income - r.total) else "—", Modifier.weight(1f),
                    if (r.income > 0) tr("of ${rmShort(r.income)} in", "dari ${rmShort(r.income)} masuk") else tr("none recorded", "tiada rekod"))
            }
        }
        if (r.byCategory.isNotEmpty()) {
            item { SectionHeader(tr("Where it went", "Ke mana duit pergi")) }
            item {
                SurfaceCard {
                    val shown = r.byCategory.take(5)
                    val max = shown.first().second
                    shown.forEachIndexed { i, (cat, amt) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(categoryVisual(cat), size = 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(cat, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(rm(amt), style = Money.Small)
                                    Text("  ${if (r.total > 0) (amt / r.total * 100).toInt() else 0}%", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.height(6.dp))
                                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                    Box(Modifier.fillMaxHeight().fillMaxWidth((amt / max).toFloat().coerceIn(0.02f, 1f)).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary))
                                }
                            }
                        }
                        if (i < shown.lastIndex) HorizontalDivider(Modifier.padding(start = 62.dp), color = LocalSemantic.current.hairline)
                    }
                }
            }
        }
        if (r.shops.isNotEmpty()) {
            item { SectionHeader(tr("Top shops", "Kedai utama")) }
            item {
                SurfaceCard {
                    r.shops.forEachIndexed { i, m ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", style = Money.Small, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(22.dp))
                            Column(Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(countOf(m.visits, "visit", "kali") + " · ${m.category}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(rm(m.total), style = Money.Small)
                        }
                        if (i < r.shops.lastIndex) HorizontalDivider(Modifier.padding(start = 38.dp), color = LocalSemantic.current.hairline)
                    }
                }
            }
        }
        r.biggest?.let { b ->
            item { SectionHeader(tr("Biggest payment", "Bayaran terbesar")) }
            item { SurfaceCard { TxnListItem(b, onClick = { onOpenTxn(b) }, showDate = true) } }
        }
        item {
            OutlinedButton(
                onClick = {
                    exporting = true
                    scope.launch {
                        runCatching { shareCsv(ctx, month) }.onFailure { error = tr("Export failed", "Eksport gagal") + ": ${friendlyError(it as? Exception ?: Exception(it))}" }
                        exporting = false
                    }
                },
                enabled = !exporting,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp).height(52.dp),
            ) {
                if (exporting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.TableChart, null, Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Export ${monthName(month)} to spreadsheet", "Eksport ${monthName(month)} ke spreadsheet"))
            }
        }
    }
}

@Composable
private fun ReportHero(r: MonthReport) {
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Brand.HeroGradient).border(1.dp, Color.White.copy(alpha = 0.08f), shape).padding(24.dp)) {
        Text((monthLabel(r.month) + if (r.finished) tr(" · wrapped", " · ringkasan") else tr(" · so far", " · setakat ini")).uppercase(),
            style = MaterialTheme.typography.labelMedium, color = Color(0xFF5EEAD4))
        Spacer(Modifier.height(10.dp))
        Text(rm(r.total), style = Money.Hero, color = Color.White)
        Text(tr("spent across", "dibelanja dalam") + " " + countOf(r.payments, "payment", "bayaran"), style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.7f))
        val p = r.previous
        if (p != null && p > 0) {
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            Spacer(Modifier.height(14.dp))
            val d = r.total - p
            val pct = (kotlin.math.abs(d) / p * 100).toInt()
            val prevName = monthName(r.month.minusMonths(1))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when { kotlin.math.abs(d) < 0.5 -> "="; d < 0 -> "↓"; else -> "↑" }, style = Money.Medium,
                    color = if (d <= 0) Color(0xFF5EEAD4) else Color(0xFFFCA5A5))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(when {
                        kotlin.math.abs(d) < 0.5 -> tr("Same as $prevName", "Sama seperti $prevName")
                        d < 0 -> tr("${rm(-d)} less than $prevName ($pct%)", "${rm(-d)} kurang dari $prevName ($pct%)")
                        else -> tr("${rm(d)} more than $prevName ($pct%)", "${rm(d)} lebih dari $prevName ($pct%)")
                    }, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    Text("$prevName: ${rm(p)}" + if (!r.finished) tr(" for the whole month", " sebulan penuh") else "",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, sub: String? = null) {
    Column(modifier.clip(MaterialTheme.shapes.large).background(LocalSemantic.current.card)
        .border(1.dp, LocalSemantic.current.hairline, MaterialTheme.shapes.large).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, style = Money.Medium, maxLines = 1)
        sub?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

// ── Spreadsheet export ─────────────────────────────────────────────────────

private fun csvCell(v: String?): String {
    val s = v.orEmpty().replace("\r", " ").replace("\n", " ")
    // Leading = + - @ would run as a formula in Excel / Sheets.
    val safe = if (s.isNotEmpty() && s[0] in "=+-@") "'$s" else s
    return if (safe.any { it == ',' || it == '"' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
}

fun toCsv(rows: List<TxnRow>): String = buildString {
    append(0xFEFF.toChar()) // so Excel opens it as UTF-8
    append("Date,Shop,Amount (RM),Type,Category,Paid with,Note\r\n")
    rows.filter { it.date <= today().toString() }.sortedWith(compareBy({ it.date }, { it.id })).forEach { t ->
        val type = when { t.isIncome -> "Income"; t.counted -> "Spending"; else -> "Not counted" }
        append(listOf(t.date, csvCell(t.merchant ?: t.note), String.format(Locale.US, "%.2f", t.amount), type,
            csvCell(t.category), csvCell(t.source), csvCell(t.note)).joinToString(","))
        append("\r\n")
    }
}

/** Every month that has data, newest first, stopping after a long empty stretch. */
private suspend fun allRows(): List<TxnRow> {
    val out = ArrayList<TxnRow>()
    var m = YearMonth.from(today())
    var empty = 0
    var seen = false
    repeat(72) {
        val rows = runCatching { loadMonth(m) }.getOrElse { MonthRepo.cached(m) ?: throw it }
        if (rows.isEmpty()) empty++ else { empty = 0; seen = true; out += rows }
        if ((seen && empty >= 4) || (!seen && empty >= 12)) return out
        m = m.minusMonths(1)
    }
    return out
}

/** Writes the CSV for [month] (null = all time) and opens the share sheet. */
suspend fun shareCsv(ctx: Context, month: YearMonth?) {
    val rows = if (month != null) runCatching { loadMonth(month) }.getOrElse { MonthRepo.cached(month) ?: throw it } else allRows()
    if (rows.isEmpty()) throw Exception("Nothing to export for ${month?.let { monthLabel(it) } ?: "any month"}")
    val name = "douitrack-${month?.toString() ?: "all-time"}.csv"
    val file = withContext(Dispatchers.IO) {
        File(ctx.cacheDir, "exports").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            .let { File(it, name) }.apply { writeText(toCsv(rows)) }
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "Douitrack · ${month?.let { monthLabel(it) } ?: "All time"}")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, tr("Share spreadsheet", "Kongsi spreadsheet")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun ExportDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val thisMonth = YearMonth.from(today())
    val options: List<YearMonth?> = listOf<YearMonth?>(null) + (0 until 12).map { thisMonth.minusMonths(it.toLong()) }
    var pick by remember { mutableStateOf<YearMonth?>(thisMonth.minusMonths(1)) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Rounded.TableChart, null) },
        title = { Text(tr("Export to spreadsheet", "Eksport ke spreadsheet")) },
        text = {
            Column {
                Text(tr("A CSV file with date, shop, amount, category, paid with and note. Opens in Excel, Google Sheets or Numbers.", "Fail CSV dengan tarikh, kedai, jumlah, kategori, cara bayar dan nota. Boleh buka di Excel, Google Sheets atau Numbers."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    options.forEach { o ->
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { pick = o }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = pick == o, onClick = { pick = o })
                            Text(o?.let { monthLabel(it) + if (it == thisMonth) tr(" (so far)", " (setakat ini)") else "" } ?: tr("All time", "Semua masa"),
                                style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                err?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true; err = null
                scope.launch {
                    try { shareCsv(ctx, pick); onDismiss() } catch (e: Exception) { err = e.message ?: friendlyError(e) }
                    busy = false
                }
            }) { Text(if (busy) tr("Preparing…", "Menyediakan…") else tr("Export", "Eksport")) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(tr("Cancel", "Batal")) } },
    )
}

/** Insights / Settings entry: "October wrapped". */
@Composable
fun ReportEntry(month: YearMonth, onClick: () -> Unit) {
    SurfaceCard(Modifier.padding(top = 10.dp), onClick = onClick) {
        SettingsRow(Icons.Rounded.Insights, tr("${monthName(month)} wrapped", "Ringkasan ${monthName(month)}"), tr("Totals, vs the month before, top shops · export", "Jumlah, banding bulan lepas, kedai utama · eksport"), onClick = onClick)
    }
}

