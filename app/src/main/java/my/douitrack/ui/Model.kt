package my.douitrack.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
    val planId: String? = null, val part: Int? = null, val parts: Int? = null, val planTotal: Double? = null,
    /** Full payment when it was split with others (amount = your share). */
    val fullAmount: Double? = null,
) {
    val isSplit get() = fullAmount != null && !isInstalment
    val isInstalment get() = planId != null && parts != null
    val upcoming get() = date > today().toString()
    /** "USD 21.60" for foreign card spend, else null. */
    val original: String? get() = if (currency != null && currency != "MYR" && foreignAmount != null)
        String.format(Locale.US, "%s %,.2f", currency, kotlin.math.abs(foreignAmount)) else null
    val title get() = merchant ?: note ?: category
    val isIncome get() = category == Categories.INCOME
    /** "+RM 1,000.00" for income and refunds, "−RM 8.90" for spending. */
    val signedText get() = if (isIncome) "+" + rm(amount) else rm(amount, sign = true)
    val counted get() = countsTowardBudget(category)
}

/** One category and the budget line it counts toward (null = tracked, not counted). */
data class CatInfo(val category: String, val line: String?, val custom: Boolean = false)

private val defaultCatalog = Categories.BUDGET_LINE.map { (c, l) -> CatInfo(c, l) }

/** This person's categories (built-ins in the usual order, then their own), from the server. */
@Volatile private var catalogFor: Summary? = null
@Volatile private var catalogCache: List<CatInfo> = emptyList()

fun catalog(): List<CatInfo> {
    val s = AppModel.summary.value
    if (catalogCache.isNotEmpty() && catalogFor === s) return catalogCache  // memoised per summary
    val list = s?.categories.orEmpty().ifEmpty { defaultCatalog }
    return list.sortedWith(compareBy({ if (Categories.ALL.contains(it.category)) Categories.ALL.indexOf(it.category) else 1000 }, { it.category }))
        .also { catalogCache = it; catalogFor = s }
}

fun lineOf(category: String): String? = catalog().firstOrNull { it.category == category }?.line

/** Same rule as the server: income and unassigned categories don't count; unknown ones fall into a line. */
fun countsTowardBudget(category: String): Boolean {
    if (category == Categories.INCOME) return false
    val c = catalog().firstOrNull { it.category == category } ?: return true
    return c.line != null
}

data class Summary(
    val month: String, val lines: List<Line>, val totalSpent: Double, val totalBudget: Double,
    val today: Double, val week: Double, val outOfBudget: Double, val recent: List<TxnRow>,
    val incomeTotal: Double = 0.0, val monthlyIncome: Double? = null, val categories: List<CatInfo> = emptyList(),
) {
    /** Income for the month: what actually came in, else the expected monthly income. */
    val income: Double? get() = if (incomeTotal > 0) incomeTotal else monthlyIncome
    val left get() = totalBudget - totalSpent
}

private fun JSONObject.str(k: String) = optString(k).takeIf { has(k) && !isNull(k) && it.isNotEmpty() }

fun txnFromJson(o: JSONObject) = TxnRow(
    id = o.getString("id"), date = o.getString("date"), amount = o.getDouble("amount"),
    merchant = o.str("merchant"), category = o.getString("category"), source = o.str("source"),
    note = o.str("note"), origin = o.str("origin"), raw = o.str("raw"),
    currency = o.str("currency"), foreignAmount = if (o.has("foreign_amount") && !o.isNull("foreign_amount")) o.getDouble("foreign_amount") else null,
    planId = o.str("plan_id"),
    part = if (o.has("part") && !o.isNull("part")) o.getInt("part") else null,
    parts = if (o.has("parts") && !o.isNull("parts")) o.getInt("parts") else null,
    planTotal = if (o.has("plan_total") && !o.isNull("plan_total")) o.getDouble("plan_total") else null,
    fullAmount = if (o.has("full_amount") && !o.isNull("full_amount")) o.getDouble("full_amount") else null,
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
    incomeTotal = j.optDouble("incomeTotal", 0.0).takeIf { !it.isNaN() } ?: 0.0,
    monthlyIncome = if (j.has("monthlyIncome") && !j.isNull("monthlyIncome")) j.getDouble("monthlyIncome") else null,
    categories = j.optJSONArray("categories")?.objects()?.map {
        CatInfo(it.getString("category"), it.str("line"), it.optBoolean("custom", false))
    }.orEmpty(),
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

    /** Set when the "update available" notification is tapped: check now, ignoring the throttle. */
    val updateRequested = MutableStateFlow(false)

    /** Appearance: "system" | "light" | "dark" (Settings). */
    val themeMode = MutableStateFlow(Graph.prefs.themeMode)
    fun setTheme(mode: String) { Graph.prefs.themeMode = mode; themeMode.value = mode }
    val language = MutableStateFlow(Graph.prefs.language)
    fun setLanguage(l: String) {
        Graph.prefs.language = l; language.value = l; Lang.current = l
        runCatching { my.douitrack.widget.BudgetWidget.update(Graph.app) }
    }

    /** Wake the server and fill caches in parallel as the app opens, so tabs show fresh data quickly. */
    fun prewarm(scope: kotlinx.coroutines.CoroutineScope) {
        if (Graph.prefs.token.isEmpty()) return
        val m = YearMonth.from(today())
        scope.launch { refresh() }
        scope.launch { runCatching { MonthRepo.fetch(m) } }
        scope.launch { runCatching { MonthRepo.fetch(m.minusMonths(1)) } }
    }
}

suspend fun loadMonth(month: YearMonth): List<TxnRow> = MonthRepo.fetch(month)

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

fun dayLabel(date: String): String {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    return when (d) {
        today() -> tr("Today", "Hari ini")
        today().minusDays(1) -> tr("Yesterday", "Semalam")
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today().year) "EEE, d MMM" else "d MMM yyyy", Lang.locale))
    }
}

fun monthLabel(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Lang.locale))


/** "Paid with" choices: the common ones plus this person's tracked payment apps. */
fun paidWithOptions(current: String? = null): List<String> =
    (listOf("Cash", "MAE QR", "Maybank CC", "MAE Debit") +
        my.douitrack.Graph.prefs.sources.filter { it.enabled }.mapNotNull { it.label } +
        listOf("Touch 'n Go", "Other") + listOfNotNull(current))
        .filterNotNull().filter { it.isNotBlank() && it != "Screenshot" }.distinct()
