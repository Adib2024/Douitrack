package my.douitrack.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import my.douitrack.Graph
import my.douitrack.net.ApiException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Drains the local queue to the ingest-txn Edge Function. Retries with backoff when offline. */
class UploadWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val dao = Graph.db.txns()
        var sent = false
        while (true) {
            val batch = dao.pending(100)
            if (batch.isEmpty()) break
            try {
                val cats = Graph.api.ingest(batch)
                batch.forEach { dao.markUploaded(it.id, cats[it.id] ?: it.category) }
                sent = true
                Graph.prefs.lastUploadError = null
            } catch (e: ApiException) {
                dao.markFailed(batch.map { it.id }, e.message ?: "error")
                Graph.prefs.lastUploadError = e.message
                // 401/400: retrying won't help until the user fixes the token / data.
                return if (e.code in 500..599 || e.code == 429) Result.retry() else Result.failure()
            } catch (e: IOException) {
                dao.markFailed(batch.map { it.id }, e.message ?: "network error")
                Graph.prefs.lastUploadError = "Offline: ${e.message}"
                return Result.retry()
            }
        }
        dao.pruneUploaded(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(90))
        // New payment → the home screen widget shows the new "left today" right away.
        // New payment → fresh numbers for the widget and the coach.
        if (sent) runCatching { Graph.refreshSummary() }
        return Result.success()
    }

    companion object {
        private val NET = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun enqueue(context: Context) {
            val req = OneTimeWorkRequestBuilder<UploadWorker>()
                .setConstraints(NET)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("upload", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }

        /** Safety net: flush anything stuck every 6 hours. */
        fun schedulePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<UploadWorker>(6, TimeUnit.HOURS).setConstraints(NET).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("upload-periodic", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
