package my.douitrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import my.douitrack.Graph
import my.douitrack.parser.Categories
import my.douitrack.ui.theme.LocalSemantic
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** A payment that looks off, and why. */
data class Check(val row: TxnRow, val reason: String)

private val EMAIL_SOURCES = setOf("gmail", "outlook", "email", "yahoo mail", "samsung email")
private const val BIG = 500.0

/** Payments worth a second look: no category, unknown person, a possible double, from an email, or unusually big. */
fun checksFor(rows: List<TxnRow>, reviewed: Set<String>): List<Check> {
    val spend = rows.filter { !it.pending && !it.isInstalment && it.id !in reviewed }
    fun date(r: TxnRow) = runCatching { LocalDate.parse(r.date) }.getOrNull()
    return spend.mapNotNull { r ->
        val reason = when {
            r.category == Categories.UNVERIFIED -> "Paid to a person: what was it for?"
            r.category == Categories.MISC -> "No category yet"
            r.category != Categories.TRANSFER_OWN && r.category != Categories.INCOME && rows.any { o ->
                o.id != r.id && abs(o.amount - r.amount) < 0.005 && o.category != Categories.TRANSFER_OWN &&
                    date(o) != null && date(r) != null && abs(date(o)!!.toEpochDay() - date(r)!!.toEpochDay()) <= 1
            } -> "Same amount as another payment: counted twice?"
            r.source?.lowercase() in EMAIL_SOURCES -> "Came from an email: the bank may have told you too"
            r.counted && r.amount >= BIG -> "Big payment: is it right?"
            else -> null
        }
        reason?.let { Check(r, it) }
    }
}

/** This month and last month, saved copies first. */
private suspend fun recentRows(): List<TxnRow> {
    val now = YearMonth.from(today())
    return listOf(now, now.minusMonths(1)).flatMap { m -> runCatching { MonthRepo.fetch(m) }.getOrElse { MonthRepo.cached(m).orEmpty() } }
}

/** Number of payments to check, for the Home banner. */
@Composable
fun rememberCheckCount(): Int {
    val version by AppModel.version.collectAsState()
    var n by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) { n = checksFor(recentRows(), Graph.prefs.reviewedIds).size }
    return n
}

@Composable
fun ReviewScreen(contentPadding: PaddingValues, onBack: () -> Unit, onOpenTxn: (TxnRow) -> Unit) {
    val version by AppModel.version.collectAsState()
    var rows by remember { mutableStateOf<List<TxnRow>?>(null) }
    var reviewed by remember { mutableStateOf(Graph.prefs.reviewedIds) }
    LaunchedEffect(version) { rows = recentRows() }
    val checks = rows?.let { checksFor(it, reviewed) }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        SubScreenHeader(tr("Check these", "Semak ini"), onBack)
        when {
            checks == null -> SurfaceCard(Modifier.padding(16.dp)) { SkeletonRows(4) }
            checks.isEmpty() -> EmptyState(Icons.Rounded.TaskAlt, tr("All good", "Semua okey"), tr("Nothing looks off in this month or last month.", "Tiada yang pelik bulan ini atau bulan lepas."))
            else -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(tr("Tap a payment to fix it, or mark it as right. Nothing changes until you do.", "Ketik bayaran untuk betulkan, atau tanda betul. Tiada yang berubah sehingga anda buat."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(checks, key = { it.row.id }) { c ->
                    SurfaceCard {
                        TxnListItem(c.row, onClick = { onOpenTxn(c.row) }, showDate = true)
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.reason, style = MaterialTheme.typography.bodySmall, color = LocalSemantic.current.warning, modifier = Modifier.weight(1f))
                            TextButton(onClick = { Graph.prefs.markReviewed(c.row.id); reviewed = Graph.prefs.reviewedIds }) { Text(tr("Looks right", "Nampak betul")) }
                        }
                    }
                }
            }
        }
    }
}
