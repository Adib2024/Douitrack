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
        Reminders.evening(applicationContext, String.format(Locale.US, "RM %,.2f", total), count)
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
