package my.douitrack.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import my.douitrack.Graph
import my.douitrack.data.LocalTxn
import my.douitrack.parser.Categories
import my.douitrack.parser.NotificationParser
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Line(val line: String, val spent: Double, val budget: Double) {
    val left get() = budget - spent
    val fraction get() = if (budget > 0) spent / budget else 0.0
}

data class TxnRow(
    val id: String, val date: String, val amount: Double, val merchant: String?, val category: String,
    val source: String?, val note: String?, val origin: String?, val raw: String? = null, val pending: Boolean = false,
    val currency: String? = null, val foreignAmount: Double? = null,
) {
    /** "USD 21.60" for foreign card spend, else null. */
    val original: String? get() = if (currency != null && currency != "MYR" && foreignAmount != null)
        String.format(Locale.US, "%s %,.2f", currency, kotlin.math.abs(foreignAmount)) else null
    val title get() = merchant ?: note ?: category
    val counted get() = countsTowardBudget(category)
}

/** Same rule as the server: known out-of-budget categories don't count; unknown ones fall into Lain-lain. */
fun countsTowardBudget(category: String): Boolean =
    !Categories.BUDGET_LINE.containsKey(category) || Categories.BUDGET_LINE[category] != null

data class Summary(
    val month: String, val lines: List<Line>, val totalSpent: Double, val totalBudget: Double,
    val today: Double, val week: Double, val outOfBudget: Double, val recent: List<TxnRow>,
) {
    val left get() = totalBudget - totalSpent
}

private fun JSONObject.str(k: String) = optString(k).takeIf { has(k) && !isNull(k) && it.isNotEmpty() }

fun txnFromJson(o: JSONObject) = TxnRow(
    id = o.getString("id"), date = o.getString("date"), amount = o.getDouble("amount"),
    merchant = o.str("merchant"), category = o.getString("category"), source = o.str("source"),
    note = o.str("note"), origin = o.str("origin"), raw = o.str("raw"),
    currency = o.str("currency"), foreignAmount = if (o.has("foreign_amount") && !o.isNull("foreign_amount")) o.getDouble("foreign_amount") else null,
)

fun LocalTxn.toRow() = TxnRow(id, date, amount, merchant, category, source, note, origin, raw, pending = true,
    currency = currency, foreignAmount = foreignAmount)

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

fun parseSummary(j: JSONObject) = Summary(
    month = j.getString("month"),
    lines = j.getJSONArray("lines").objects().map { Line(it.getString("line"), it.getDouble("spent"), it.getDouble("budget")) },
    totalSpent = j.getDouble("totalSpent"), totalBudget = j.getDouble("totalBudget"),
    today = j.getDouble("todayTotal"), week = j.getDouble("weekTotal"), outOfBudget = j.getDouble("outOfBudget"),
    recent = j.getJSONArray("recent").objects().map(::txnFromJson),
)

/** App-wide state for the dashboard, shared by Home and the edit sheet. */
object AppModel {
    private val _summary = MutableStateFlow(
        Graph.prefs.cachedSummary?.let { runCatching { parseSummary(JSONObject(it)) }.getOrNull() }
    )
    val summary: StateFlow<Summary?> = _summary.asStateFlow()
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    /** Bumped after any edit so open lists reload. */
    val version = MutableStateFlow(0)

    suspend fun refresh() {
        loading.value = true
        try {
            _summary.value = parseSummary(Graph.refreshSummary())
            error.value = null
        } catch (e: Exception) {
            error.value = friendlyError(e)
        } finally {
            loading.value = false
        }
    }

    fun changed() { version.value++ }
}

suspend fun loadMonth(month: YearMonth): List<TxnRow> =
    JSONObject(Graph.api.txns(month.toString())).getJSONArray("txns").objects().map(::txnFromJson)

fun friendlyError(e: Exception): String {
    val m = e.message.orEmpty()
    return when {
        m.contains("401") || m.contains("token", true) -> "Token not accepted — check Settings → Sync"
        m.contains("Unable to resolve host") || m.contains("timeout", true) || m.contains("failed to connect", true) -> "You're offline — showing saved data"
        m.isBlank() -> "Something went wrong"
        else -> m
    }
}

// ── Formatting ─────────────────────────────────────────────────────────────
fun rm(v: Double, sign: Boolean = false): String {
    val s = String.format(Locale.US, "RM %,.2f", kotlin.math.abs(v))
    return when {
        v < 0 -> "+$s"            // refunds read as money back
        sign && v > 0 -> "−$s"
        else -> s
    }
}

fun rmShort(v: Double): String = if (kotlin.math.abs(v) >= 1000) String.format(Locale.US, "RM %,.0f", v) else rm(v)

fun today(): LocalDate = LocalDate.now(NotificationParser.MY_ZONE)

private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
fun dayLabel(date: String): String {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    return when (d) {
        today() -> "Today"
        today().minusDays(1) -> "Yesterday"
        else -> d.format(dayFmt)
    }
}

fun monthLabel(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
