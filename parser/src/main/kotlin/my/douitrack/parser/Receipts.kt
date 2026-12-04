package my.douitrack.parser

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/**
 * Reads a photo of a Malaysian shop receipt: the TOTAL (not subtotal / SST / rounding / cash / change),
 * the date printed on it, the shop name and the item lines.
 */
object Receipts {
    private val MONEY = Regex("(?:RM\\s?)?(\\d{1,3}(?:,\\d{3})*\\.\\d{2}|\\d+\\.\\d{2})(?!\\d)", RegexOption.IGNORE_CASE)
    private val STRONG = Regex("grand\\s*total|jumlah\\s*besar|total\\s*(?:amount\\s*)?(?:due|payable|incl|inclusive|rounded|\\(rm\\)|rm)|amount\\s*(?:due|payable)|net\\s*(?:total|amount)|jumlah\\s*bayaran", RegexOption.IGNORE_CASE)
    private val PLAIN = Regex("\\b(total|jumlah|amount)\\b", RegexOption.IGNORE_CASE)
    private val NOT_TOTAL = Regex("sub\\s*-?\\s*total|subtotal|total\\s*(?:sst|gst|tax|cukai|disc|discount|qty|quantity|item|savings?|excl|exclusive|before)|before\\s*(?:sst|tax)|excl", RegexOption.IGNORE_CASE)
    /** Lines that are never items. */
    private val NOT_ITEM = Regex("total|jumlah|sst|gst|tax|cukai|service\\s*(?:charge|tax)|rounding|round|adj|cash|tunai|change|baki|balance|tender|paid|visa|master|card|kad|debit|credit|duitnow|qr|ewallet|tng|grab|boost|discount|diskaun|disc|voucher|points?|invoice|receipt|resit|bill\\b|table|meja|cashier|server|date|time|tarikh|tel|phone|fax|reg|no\\.|ref|approval|terminal|member|qty|price|amount|amaun|description", RegexOption.IGNORE_CASE)
    private val HEADER_NOISE = Regex("^(tax invoice|invoice|receipt|resit|official receipt|simplified tax invoice|welcome|selamat datang|thank you|terima kasih|bill|order|cash sale|copy)\\b", RegexOption.IGNORE_CASE)
    private val COMPANY_REG = Regex("\\(\\s*\\d{5,}|sdn\\.?\\s*bhd|\\bbhd\\b|\\benterprise\\b|\\(\\s*[a-z]{2}\\d+|reg\\.? no|co\\.? no|sst\\s*(?:id|reg)|gst\\s*(?:id|reg)", RegexOption.IGNORE_CASE)

    private val NUMERIC_DATE = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})|(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{2,4})")
    private val NAMED_DATE = Regex("(\\d{1,2})[\\s-]+(jan|feb|mar|apr|may|mei|jun|jul|aug|ogos|sep|oct|okt|nov|dec|dis)[a-z]*[\\s-,]+(\\d{2,4})", RegexOption.IGNORE_CASE)
    private val MONTHS = mapOf("jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "mei" to 5, "jun" to 6, "jul" to 7, "aug" to 8, "ogos" to 8,
        "sep" to 9, "oct" to 10, "okt" to 10, "nov" to 11, "dec" to 12, "dis" to 12)

    /** 2 = definitely the amount paid, 1 = a plain "total" line, null = not a total. */
    fun totalKind(text: String): Int? = when {
        NOT_TOTAL.containsMatchIn(text) -> null
        STRONG.containsMatchIn(text) -> 2
        PLAIN.containsMatchIn(text) && !Regex("amount", RegexOption.IGNORE_CASE).matches(text.trim()) -> 1
        else -> null
    }

    private fun money(s: String) = MONEY.findAll(s).lastOrNull()?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

    /** The money value on this line, or on the same row to its right. */
    private fun rowValue(l: OcrLine, all: List<OcrLine>): Double? =
        money(l.text) ?: all.filter { it !== l && it.left > l.left && abs(it.centerY - l.centerY) < maxOf(l.height, 12) * 0.7 }
            .sortedBy { it.left }.firstNotNullOfOrNull { money(it.text) }

    fun parse(lines: List<OcrLine>, today: LocalDate): ScannedTxn? {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedWith(compareBy({ it.top }, { it.left }))
        // Total: the strongest "total" line with a value; ties → the largest (incl. SST beats excl.).
        val totals = sorted.mapNotNull { l -> totalKind(l.text)?.let { k -> rowValue(l, sorted)?.let { v -> Triple(l, k, v) } } }
            .filter { it.third > 0 }
        val best = totals.maxWithOrNull(compareBy({ it.second }, { it.third }))
        val amount = best?.third ?: sorted.mapNotNull { l -> if (Regex("RM", RegexOption.IGNORE_CASE).containsMatchIn(l.text)) money(l.text) else null }.maxOrNull()
            ?: return null
        val totalTop = best?.first?.top ?: Int.MAX_VALUE
        val firstTotalTop = totals.minOfOrNull { it.first.top } ?: totalTop

        val shop = sorted.take(8).firstOrNull { l ->
            val t = l.text.trim()
            t.count { it.isLetter() } >= 3 && money(t) == null && !HEADER_NOISE.containsMatchIn(t) &&
                NUMERIC_DATE.find(t) == null && !Regex("^(no|lot|jalan|jln|tel|www|http)", RegexOption.IGNORE_CASE).containsMatchIn(t)
        }?.text?.trim()?.let { cleanShop(it) } ?: "Receipt"

        return ScannedTxn(date(sorted, today) ?: today, amount, income = false, description = shop,
            items = items(sorted, minOf(firstTotalTop, totalTop)), isReceipt = true)
    }

    private fun cleanShop(s: String) = s.replace(Regex("\\(.*$"), "").replace(COMPANY_REG) { "" }.replace(Regex("\\s+"), " ").trim().ifEmpty { s.trim() }.take(60)

    /** Item lines: text on the left with a price on the same row, above the first total. */
    private fun items(lines: List<OcrLine>, stopTop: Int): List<String> {
        val out = ArrayList<String>()
        val used = HashSet<OcrLine>()
        for (l in lines) {
            if (l.top >= stopTop || l in used) continue
            val t = l.text.trim()
            if (t.count { it.isLetter() } < 2 || NOT_ITEM.containsMatchIn(t) || NUMERIC_DATE.containsMatchIn(t) || COMPANY_REG.containsMatchIn(t)) continue
            // Price column on the right wins ("Milo ais 2 x 3.50   7.00"); else a price at the end of the line.
            val right = lines.filter { it !== l && it.left > l.right - 4 && abs(it.centerY - l.centerY) < maxOf(l.height, 12) * 0.7 }
                .sortedBy { it.left }
            val rightPrice = right.lastOrNull()?.let { money(it.text) }
            val inline = MONEY.findAll(t).lastOrNull()
            val price: Double
            var name: String
            if (rightPrice != null) {
                used += right; price = rightPrice; name = t
            } else if (inline != null && inline.range.first > 0) {
                price = inline.groupValues[1].replace(",", "").toDouble()
                name = t.substring(0, inline.range.first)
            } else continue
            name = name.replace(Regex("^\\d+\\s*[xX@]\\s*"), "")          // "2 x Teh tarik"
                .replace(Regex("\\s+\\d+\\s*[xX@]\\s*[\\d.]*\\s*$"), "")      // "Teh tarik 2 x 1.40"
                .replace(Regex("\\s+(RM)?\\s*$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+"), " ").trim().trimEnd(':', '-', '.')
            if (name.count { it.isLetter() } < 2 || price <= 0) continue
            val qty = Regex("^(\\d+)\\s*[xX@]\\s*|\\s(\\d+)\\s*[xX]\\s*[\\d.]*\\s*$").find(t)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
            out += (if (qty != null && qty != "1") "$name ×$qty" else name).replaceFirstChar { it.uppercase() } + " " + String.format(Locale.US, "%.2f", price)
            if (out.size >= 25) break
        }
        return out
    }

    private fun date(lines: List<OcrLine>, today: LocalDate): LocalDate? {
        fun ok(d: LocalDate) = !d.isAfter(today.plusDays(1)) && d.isAfter(today.minusYears(1))
        for (l in lines) {
            NAMED_DATE.find(l.text)?.let { m ->
                val mon = MONTHS[m.groupValues[2].lowercase().take(4).let { if (it in MONTHS) it else it.take(3) }] ?: return@let
                val y = m.groupValues[3].toInt().let { if (it < 100) 2000 + it else it }
                runCatching { LocalDate.of(y, mon, m.groupValues[1].toInt()) }.getOrNull()?.takeIf(::ok)?.let { return it }
            }
            NUMERIC_DATE.find(l.text)?.let { m ->
                val g = m.groupValues
                val d = if (g[1].isNotEmpty()) runCatching { LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt()) }.getOrNull()
                else {
                    val y = g[6].toInt().let { if (it < 100) 2000 + it else it }
                    // Malaysia writes day first.
                    runCatching { LocalDate.of(y, g[5].toInt(), g[4].toInt()) }.getOrNull()
                }
                d?.takeIf(::ok)?.let { return it }
            }
        }
        return null
    }

}
