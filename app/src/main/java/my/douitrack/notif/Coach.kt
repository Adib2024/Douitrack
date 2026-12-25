package my.douitrack.notif

import android.content.Context
import my.douitrack.Graph
import my.douitrack.parser.NotificationParser
import my.douitrack.ui.Summary
import java.time.LocalDateTime
import java.util.Locale

/**
 * Active coach: short, timely nudges after each new payment.
 *  - a budget line passes 80% or 100% (once per line, per threshold, per month)
 *  - today's spending runs well past the day's share (once per day)
 * Quiet hours 22:00–08:00; nothing is repeated.
 */
object Coach {
    private fun rm(v: Double) = String.format(Locale.US, "RM %,.2f", v)
    private fun rm0(v: Double) = String.format(Locale.US, "RM %,.0f", v)

    fun check(ctx: Context, s: Summary) {
        val p = Graph.prefs
        if (!p.coach) return
        val now = LocalDateTime.now(NotificationParser.MY_ZONE)
        if (now.hour < 8 || now.hour >= 22) return
        val month = now.toLocalDate().toString().take(7)
        if (s.month != month || s.totalBudget <= 0) return
        val bm = p.language == "ms"
        val daysLeft = now.toLocalDate().lengthOfMonth() - now.dayOfMonth + 1
        val sent = p.coachSent.filter { it.startsWith(month) }.toMutableSet()

        // First check of a month (or right after install): note the lines already past a threshold silently,
        // except the worst one, so you get one useful nudge instead of a burst.
        if ("$month:init" !in sent) {
            sent += "$month:init"
            s.lines.filter { it.budget > 0 }.sortedByDescending { it.spent / it.budget }.drop(1).forEach { l ->
                val f = l.spent / l.budget
                if (f >= 0.8) sent += "$month:line:${l.line}:80"
                if (f >= 1.0) sent += "$month:line:${l.line}:100"
            }
            p.coachSent = sent
        }

        // 1) A budget line crossing 80% / 100% — the most over one first.
        for (l in s.lines.filter { it.budget > 0 }.sortedByDescending { it.spent / it.budget }) {
            val frac = l.spent / l.budget
            val level = when { frac >= 1.0 -> 100; frac >= 0.8 -> 80; else -> continue }
            val key = "$month:line:${l.line}:$level"
            if (key in sent) continue
            sent += key; if (level == 100) sent += "$month:line:${l.line}:80"
            val left = l.budget - l.spent
            val (title, text) = if (level == 100) {
                (if (bm) "${l.line}: bajet habis" else "${l.line}: budget used up") to
                    (if (bm) "Terlebih ${rm(-left)} dengan $daysLeft hari lagi. Cuba kurangkan ${l.line} sampai hujung bulan, atau pindah bajet dari baris lain."
                    else "${rm(-left)} over with $daysLeft days to go. Ease off ${l.line} until month end, or move budget from another line.")
            } else {
                val perDay = left / daysLeft
                (if (bm) "${l.line}: 80% dah guna" else "${l.line}: 80% used") to
                    (if (bm) "Baki ${rm(left)} untuk $daysLeft hari — lebih kurang ${rm(perDay)} sehari."
                    else "${rm(left)} left for $daysLeft days — about ${rm(perDay)} a day.")
            }
            Reminders.coach(ctx, title, text)
            p.coachSent = sent
            return   // one nudge at a time
        }

        // 2) Today running hot: more than 1.5× the day's share and at least RM 20 over it.
        val leftMorning = s.left + s.today
        val share = if (leftMorning > 0) leftMorning / daysLeft else 0.0
        val dayKey = "$month:day:${now.toLocalDate()}"
        if (dayKey !in sent && s.today > share * 1.5 && s.today - share >= 20) {
            sent += dayKey
            val tomorrow = (s.left.coerceAtLeast(0.0)) / (daysLeft - 1).coerceAtLeast(1)
            Reminders.coach(ctx,
                if (bm) "Hari ini dah ${rm(s.today)}" else "${rm(s.today)} spent today",
                if (bm) "Bajet harian anda ${rm0(share)}. Esok cuba bawah ${rm0(tomorrow)} untuk kekal terkawal."
                else "Your daily share was ${rm0(share)}. Aim for under ${rm0(tomorrow)} tomorrow to stay on track.")
            p.coachSent = sent
        }
    }

    /** Evening line: what's left and a tip that fits how the month is going. */
    fun eveningText(s: Summary?, count: Int, bm: Boolean): String {
        val base = if (bm) "$count bayaran direkod." else "$count payment${if (count == 1) "" else "s"} recorded."
        if (s == null || s.totalBudget <= 0) return base + if (bm) " Ada bayar tunai atau QR Samsung Wallet? Ketik untuk tambah." else " Paid cash or by Samsung Wallet QR? Tap to add."
        val now = LocalDateTime.now(NotificationParser.MY_ZONE).toLocalDate()
        val daysLeft = (now.lengthOfMonth() - now.dayOfMonth).coerceAtLeast(1)   // from tomorrow
        val tip = when {
            s.left < 0 -> if (bm) "Terlebih bajet ${rm(-s.left)}. Cuba hari tanpa belanja esok." else "Over budget by ${rm(-s.left)}. Try a no-spend day tomorrow."
            else -> {
                val perDay = s.left / daysLeft
                if (bm) "Baki ${rm(s.left)} — ${rm(perDay)} sehari untuk $daysLeft hari lagi."
                else "${rm(s.left)} left — ${rm(perDay)} a day for the next $daysLeft days."
            }
        }
        return "$base $tip" + if (bm) " Ada yang tertinggal? Ketik untuk tambah." else " Missed anything? Tap to add."
    }
}
