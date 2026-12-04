package my.douitrack.parser

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One line of recognised text with its position on the screenshot (pixels). */
data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerY get() = (top + bottom) / 2
    val height get() = bottom - top
}

/** A payment read from a screenshot. amount > 0; [income] true for money in. */
data class ScannedTxn(val date: LocalDate, val amount: Double, val income: Boolean, val description: String) {
    /** Cleaned-up name: "DUITNOW QR POUHASIKIN *2070741175" -> "POUHASIKIN". */
    val merchant: String get() = ScreenshotParser.cleanDescription(description)
    val isQr: Boolean get() = description.contains("QR", ignoreCase = true)
}

/**
 * Reads a bank-app transaction history screenshot (rows of "description … −RM 9.00" under date
 * headers like "Today", "Yesterday", "2 Dec 2026"). Falls back to a receipt: the TOTAL amount and
 * the first line as the shop name. Pure JVM so it's unit-tested with real layouts.
 */
object ScreenshotParser {
    private val AMOUNT = Regex("^([-−+]?)\\s*RM\\s?([\\d,]+\\.\\d{2})$", RegexOption.IGNORE_CASE)
    private val ANY_AMOUNT = Regex("RM\\s?([\\d,]+\\.\\d{2})", RegexOption.IGNORE_CASE)
    private val DATE_FMT = listOf("d MMM yyyy", "d MMMM yyyy", "dd MMM yyyy", "d/M/yyyy", "dd/MM/yyyy")
        .map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }
    private val TOTAL = Regex("\\b(total|jumlah|grand total|amount due|amount paid|net total)\\b", RegexOption.IGNORE_CASE)
    private val NOISE = Regex("^(transactions?|transaction history|today|yesterday|filter|search|income|expense|balance)$", RegexOption.IGNORE_CASE)

    fun parseDateHeader(text: String, today: LocalDate): LocalDate? {
        val t = text.trim().trimEnd(',').trim()
        if (t.equals("today", true) || t.equals("hari ini", true)) return today
        if (t.equals("yesterday", true) || t.equals("semalam", true)) return today.minusDays(1)
        val noWeekday = t.replace(Regex("^(mon|tue|wed|thu|fri|sat|sun)[a-z]*,?\\s+", RegexOption.IGNORE_CASE), "")
        for (f in DATE_FMT) runCatching { return LocalDate.parse(noWeekday, f) }
        return null
    }

    fun parse(lines: List<OcrLine>, today: LocalDate): List<ScannedTxn> {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { it.top }
        val amounts = sorted.mapNotNull { l -> AMOUNT.find(l.text.trim())?.let { l to it } }
        val looksLikeReceipt = amounts.size < 2 && sorted.any { TOTAL.containsMatchIn(it.text) }
        if (amounts.isEmpty() || looksLikeReceipt) return listOfNotNull(receipt(sorted, today))

        val headers = sorted.mapNotNull { l -> parseDateHeader(l.text, today)?.let { l to it } }
        val used = HashSet<OcrLine>()
        val out = ArrayList<ScannedTxn>()
        amounts.forEachIndexed { i, (amtLine, m) ->
            val value = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return@forEachIndexed
            // Row band: halfway to the neighbouring amounts (rows are evenly spaced in these lists).
            val prev = amounts.getOrNull(i - 1)?.first
            val next = amounts.getOrNull(i + 1)?.first
            val upper = prev?.let { (it.centerY + amtLine.centerY) / 2 } ?: (amtLine.centerY - amtLine.height * 3)
            val lower = next?.let { (it.centerY + amtLine.centerY) / 2 } ?: (amtLine.centerY + amtLine.height * 3)
            // A date header between the previous row and this one starts a new day.
            val headerAbove = headers.lastOrNull { (h, _) -> h.centerY < amtLine.centerY }
            val desc = sorted.filter { l ->
                l !in used && l != amtLine && l.right <= amtLine.left + 8 && l.centerY in upper..lower &&
                    (headerAbove == null || l.top > headerAbove.first.bottom) &&
                    headers.none { it.first == l } && AMOUNT.find(l.text.trim()) == null && !NOISE.matches(l.text.trim())
            }
            used += desc
            val date = headerAbove?.second ?: today
            val description = desc.sortedBy { it.top }.joinToString(" ") { it.text.trim() }
            if (description.isNotBlank()) out += ScannedTxn(date, value, income = m.groupValues[1].isEmpty(), description = description)
        }
        return out
    }

    /** Receipt: the amount on the TOTAL line (else the largest), shop = first meaningful line. */
    private fun receipt(lines: List<OcrLine>, today: LocalDate): ScannedTxn? {
        val total = lines.firstOrNull { TOTAL.containsMatchIn(it.text) && ANY_AMOUNT.containsMatchIn(it.text) }
            ?.let { ANY_AMOUNT.find(it.text) }
            ?: lines.firstOrNull { TOTAL.containsMatchIn(it.text) }?.let { t ->
                // amount on the same row, to the right
                lines.filter { it != t && kotlin.math.abs(it.centerY - t.centerY) < t.height && it.left > t.left }
                    .firstNotNullOfOrNull { ANY_AMOUNT.find(it.text) ?: Regex("([\\d,]+\\.\\d{2})").find(it.text) }
            }
            ?: lines.mapNotNull { ANY_AMOUNT.find(it.text) }.maxByOrNull { it.groupValues[1].replace(",", "").toDouble() }
            ?: return null
        val value = total.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        val shop = lines.firstOrNull { it.text.trim().length >= 3 && !ANY_AMOUNT.containsMatchIn(it.text) && it.text.any { c -> c.isLetter() } }
            ?.text?.trim() ?: "Receipt"
        val date = lines.firstNotNullOfOrNull { l ->
            Regex("(\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4})").find(l.text)?.value?.let { d ->
                listOf("d/M/yyyy", "d-M-yyyy", "d/M/yy", "d-M-yy").firstNotNullOfOrNull { p ->
                    runCatching { LocalDate.parse(d, DateTimeFormatter.ofPattern(p)) }.getOrNull()
                }
            }
        } ?: today
        return ScannedTxn(date, value, income = false, description = shop)
    }

    private val PREFIXES = Regex("^(duitnow\\s*qr\\s*-?|duitnow\\s*-?|mbb\\s*ct\\s*-?|ibg\\s*-?|fund transfer|transfer to|qr\\s*payment)\\s*", RegexOption.IGNORE_CASE)

    fun cleanDescription(desc: String): String {
        var d = desc.replace(Regex("\\s+"), " ").trim()
        d = d.replace(Regex("\\*?\\s*\\bfund transfer\\b", RegexOption.IGNORE_CASE), " ")
        d = d.replace(Regex("\\*\\S*"), " ")                 // "*2070741175", "*XXXX-XXXX-XXXX"
        d = PREFIXES.replace(d, "")
        d = d.replace(Regex("^\\d{6,}\\s+"), "")              // leading reference numbers
        d = d.replace(Regex("\\s+"), " ").trim().trim('-', '*', ' ')
        return d.take(80).ifEmpty { desc.trim().take(80) }
    }
}
