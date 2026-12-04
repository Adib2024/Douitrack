package my.douitrack.ui

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

data class DayStat(val date: LocalDate, val total: Double, val txns: List<TxnRow>) {
    val future get() = date.isAfter(today())
}

data class MerchantStat(val name: String, val visits: Int, val total: Double, val category: String)

data class InsightsData(
    val month: YearMonth,
    val days: List<DayStat>,               // every day of the month (future days have total 0)
    val total: Double,                     // counted spending this month (so far)
    val dailyBudget: Double,
    val daysElapsed: Int,
    val byCategory: List<Pair<String, Double>>,
    val merchants: List<MerchantStat>,
    val lastMonthSamePoint: Double?,       // last month's spending up to the same day; null if unknown
    val streakUnder: Int,                  // consecutive days (ending today) at or under the daily budget
) {
    val average get() = if (daysElapsed > 0) total / daysElapsed else 0.0
    val highest get() = days.filter { !it.future }.maxByOrNull { it.total }?.takeIf { it.total > 0 }
}

/** Pure function: everything the Insights tab shows, derived from the month's transactions. */
fun buildInsights(month: YearMonth, rows: List<TxnRow>, previous: List<TxnRow>?, monthlyBudget: Double): InsightsData {
    val counted = rows.filter { it.counted && it.date <= today().toString() }
    val byDate = counted.groupBy { runCatching { LocalDate.parse(it.date) }.getOrNull() }
    val t = today()
    val isCurrent = month == YearMonth.from(t)
    val lastDay = if (isCurrent) t.dayOfMonth else month.lengthOfMonth()
    val days = (1..month.lengthOfMonth()).map { d ->
        val date = month.atDay(d)
        val list = byDate[date].orEmpty()
        DayStat(date, list.sumOf { it.amount }, list)
    }
    val total = counted.sumOf { it.amount }
    val dailyBudget = monthlyBudget / month.lengthOfMonth()

    val byCategory = counted.groupBy { it.category }
        .map { (c, l) -> c to l.sumOf { it.amount } }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }

    val merchants = counted.filter { it.merchant != null && it.amount > 0 }
        .groupBy { it.merchant!!.uppercase(Locale.ROOT).trim() }
        .map { (_, l) -> MerchantStat(l.first().merchant!!, l.size, l.sumOf { it.amount }, l.first().category) }
        .sortedByDescending { it.total }
        .take(5)

    val lastSame = previous?.let { prev ->
        prev.filter { it.counted }
            .filter { runCatching { LocalDate.parse(it.date).dayOfMonth <= lastDay }.getOrDefault(false) }
            .sumOf { it.amount }
    }

    var streak = 0
    if (isCurrent) {
        for (d in days.take(lastDay).asReversed()) { if (d.total <= dailyBudget) streak++ else break }
    }

    return InsightsData(month, days, total, dailyBudget, lastDay, byCategory, merchants, lastSame, streak)
}

/** Heatmap bucket relative to the daily budget: 0 = nothing, 1..4 = more → darker; 4 = over budget. */
fun heatBucket(total: Double, dailyBudget: Double): Int = when {
    total <= 0.0 -> 0
    total <= dailyBudget * 0.25 -> 1
    total <= dailyBudget * 0.6 -> 2
    total <= dailyBudget -> 3
    else -> 4
}

