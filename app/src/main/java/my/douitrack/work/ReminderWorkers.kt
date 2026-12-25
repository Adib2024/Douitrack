package my.douitrack.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import my.douitrack.Graph
import my.douitrack.notif.Reminders
import my.douitrack.parser.NotificationParser
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDateTime
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Samsung Wallet posted something payment-like. Two minutes later: if no payment was captured
 * around that time (a card tap still produces MAE's "Card Transaction"), nudge to add it manually.
 */
class WalletCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!Graph.prefs.walletReminder) return Result.success()
        val at = inputData.getLong(KEY_AT, System.currentTimeMillis())
        val window = TimeUnit.MINUTES.toMillis(3)
        val captured = Graph.db.txns().createdBetween(at - window, at + window)
        if (captured == 0) Reminders.walletNudge(applicationContext)
        return Result.success()
    }

    companion object {
        private const val KEY_AT = "at"
        fun schedule(ctx: Context, postedAt: Long) {
            val req = OneTimeWorkRequestBuilder<WalletCheckWorker>()
                .setInitialDelay(2, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_AT to postedAt))
                .build()
            // Several Samsung Wallet notifications for one payment collapse into one check.
            WorkManager.getInstance(ctx).enqueueUniqueWork("wallet-check", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

/** 9 pm daily: "Today: RM X tracked … anything paid by Samsung Wallet QR or cash?" */
class EveningWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val now = LocalDateTime.now(NotificationParser.MY_ZONE)
        if (now.hour < 19) return Result.success() // periodic drift guard: only in the evening
        // Instalment parts due tomorrow (SPayLater, Atome…) — independent of the check-in switch.
        runCatching {
            val tomorrow = now.toLocalDate().plusDays(1).toString()
            my.douitrack.ui.loadPlans().forEach { p ->
                p.parts.firstOrNull { it.date == tomorrow }?.let { part ->
                    Reminders.instalmentDue(applicationContext, p.merchant ?: p.category, part.part, p.count, String.format(Locale.US, "RM %,.2f", part.amount))
                }
            }
        }
        if (!Graph.prefs.eveningReminder) return Result.success()
        val today = now.toLocalDate().toString()
        // Prefer the server's numbers; fall back to the cached summary when offline.
        val json = runCatching { Graph.refreshSummary() }.getOrNull()
            ?: Graph.prefs.cachedSummary?.let { runCatching { JSONObject(it) }.getOrNull() }
        val total = json?.optDouble("todayTotal") ?: 0.0
        val count = json?.optJSONArray("recent")?.let { a -> (0 until a.length()).count { a.getJSONObject(it).optString("date") == today } } ?: 0
        val summary = json?.let { runCatching { my.douitrack.ui.parseSummary(it) }.getOrNull() }
        Reminders.evening(applicationContext, String.format(Locale.US, "RM %,.2f", total),
            my.douitrack.notif.Coach.eveningText(summary, count, Graph.prefs.language == "ms"))
        return Result.success()
    }

    companion object {
        /** (Re)schedule daily at ~21:00 Malaysia time. */
        fun schedule(ctx: Context, replace: Boolean = false) {
            val now = LocalDateTime.now(NotificationParser.MY_ZONE)
            var next = now.toLocalDate().atTime(21, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val req = PeriodicWorkRequestBuilder<EveningWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "evening", if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, req,
            )
        }
    }
}

/** Every ~6 h: if GitHub has a newer release, notify once per version. */
class UpdateCheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val r = runCatching { my.douitrack.update.Updater.latest() }.getOrNull() ?: return Result.success()
        if (my.douitrack.update.Updater.isNewer(r) && Graph.prefs.lastNotifiedUpdate != r.tag) {
            Reminders.update(applicationContext, r.tag)
            Graph.prefs.lastNotifiedUpdate = r.tag
        }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<UpdateCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("update-check", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

/** Sunday ~8 pm: "Your week: RM X · RM Y less than last week · Makan was most". */
class WeeklyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!Graph.prefs.weeklySummary || Graph.prefs.token.isEmpty()) return Result.success()
        val now = LocalDateTime.now(NotificationParser.MY_ZONE)
        if (now.dayOfWeek != java.time.DayOfWeek.SUNDAY || now.hour < 18) return Result.success() // drift guard
        val budget = runCatching { Graph.refreshSummary().optDouble("totalBudget") }.getOrNull()
            ?.takeIf { !it.isNaN() } ?: my.douitrack.parser.Categories.BUDGETS.values.sum()
        val w = runCatching { my.douitrack.ui.loadWeek(my.douitrack.ui.weekStart(now.toLocalDate()), budget) }.getOrNull() ?: return Result.retry()
        val money = { v: Double -> String.format(Locale.US, "RM %,.2f", v) }
        val vs = w.lastWeek?.takeIf { it > 0 }?.let { last ->
            val d = w.total - last
            if (d <= 0) "${money(-d)} less than last week" else "${money(d)} more than last week"
        }
        val top = w.byLine.firstOrNull()?.first?.let { "$it was most" }
        Reminders.weekly(applicationContext, money(w.total), listOfNotNull(vs, top, "tap to see the details").joinToString(" · "))
        return Result.success()
    }

    companion object {
        /** Weekly, first run next Sunday ~20:00 Malaysia time. */
        fun schedule(ctx: Context) {
            val now = LocalDateTime.now(NotificationParser.MY_ZONE)
            var next = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY)).atTime(20, 0)
            if (!next.isAfter(now)) next = next.plusWeeks(1)
            val req = PeriodicWorkRequestBuilder<WeeklyWorker>(7, TimeUnit.DAYS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("weekly", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

/** Daily ~9 am: on the 1st (or the next run after it), "November wrapped: RM X". Once per month. */
class MonthlyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!Graph.prefs.monthlyReport || Graph.prefs.token.isEmpty()) return Result.success()
        val now = LocalDateTime.now(NotificationParser.MY_ZONE)
        if (now.dayOfMonth > 3 || now.hour < 8) return Result.success()
        val month = java.time.YearMonth.from(now).minusMonths(1)
        if (Graph.prefs.lastMonthlyNotified == month.toString()) return Result.success()
        val r = runCatching {
            my.douitrack.ui.buildReport(month, my.douitrack.ui.loadMonth(month),
                runCatching { my.douitrack.ui.loadMonth(month.minusMonths(1)) }.getOrNull())
        }.getOrNull() ?: return Result.retry()
        if (r.payments == 0) { Graph.prefs.lastMonthlyNotified = month.toString(); return Result.success() }
        val money = String.format(Locale.US, "RM %,.2f", r.total)
        Reminders.monthly(applicationContext, month.toString(), "${my.douitrack.ui.monthName(month)} wrapped: $money",
            listOf(my.douitrack.ui.reportBlurb(r), "tap to see your month").filter { it.isNotEmpty() }.joinToString(" · "))
        Graph.prefs.lastMonthlyNotified = month.toString()
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val now = LocalDateTime.now(NotificationParser.MY_ZONE)
            var next = now.toLocalDate().atTime(9, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val req = PeriodicWorkRequestBuilder<MonthlyWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("monthly", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

/**
 * Every ~4 h: if no payment app has been read for [STALE_HOURS], nudge Android to reconnect our
 * listener and tell the user once (per gap), so a silent stop costs hours, not a week.
 */
class TrackingWatchWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val last = Graph.prefs.lastSourceNotif
        if (last == 0L || !my.douitrack.ui.hasNotificationAccess(ctx)) return Result.success()
        if (System.currentTimeMillis() - last < TimeUnit.HOURS.toMillis(STALE_HOURS)) return Result.success()
        runCatching {
            android.service.notification.NotificationListenerService.requestRebind(
                android.content.ComponentName(ctx, my.douitrack.notif.TxnListenerService::class.java))
        }
        val hour = LocalDateTime.now(NotificationParser.MY_ZONE).hour
        if (Graph.prefs.staleWarnedFor != last && hour in 9..21) {
            Reminders.trackingStopped(ctx, staleSince(last))
            Graph.prefs.staleWarnedFor = last
        }
        return Result.success()
    }

    companion object {
        const val STALE_HOURS = 30L
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<TrackingWatchWorker>(4, TimeUnit.HOURS).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("tracking-watch", ExistingPeriodicWorkPolicy.KEEP, req)
        }
        /** "Tue, 10 Dec, 3:15 pm" in the app's language. */
        fun staleSince(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(NotificationParser.MY_ZONE)
            .format(java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM, h:mm a",
                if (Graph.prefs.language == "ms") my.douitrack.ui.Lang.MALAY else Locale.ENGLISH))
    }
}
