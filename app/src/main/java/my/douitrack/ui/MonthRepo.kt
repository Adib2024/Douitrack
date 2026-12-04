package my.douitrack.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import my.douitrack.Graph
import org.json.JSONObject
import java.io.File
import java.time.YearMonth
import java.util.concurrent.ConcurrentHashMap

/**
 * Month transaction lists for Activity & Insights: show the saved copy instantly, refresh in
 * the background, and share one network request when two screens ask for the same month.
 * Copies live in app-private storage (backups are disabled for this app).
 */
object MonthRepo {
    private val mem = ConcurrentHashMap<YearMonth, List<TxnRow>>()
    private val inflight = HashMap<YearMonth, Deferred<List<TxnRow>>>()
    private val lock = Mutex()

    private fun file(m: YearMonth) = File(Graph.app.filesDir, "cache/txns-$m.json")

    private fun parse(text: String): List<TxnRow> = JSONObject(text).getJSONArray("txns").let { a ->
        (0 until a.length()).map { txnFromJson(a.getJSONObject(it)) }
    }

    /** Saved copy (memory, else disk), or null if this month was never loaded. */
    fun cached(m: YearMonth): List<TxnRow>? = mem[m] ?: runCatching {
        file(m).takeIf { it.exists() }?.readText()?.let(::parse)
    }.getOrNull()?.also { mem[m] = it }

    /** Fresh copy from the server; concurrent callers for the same month share one request. */
    suspend fun fetch(m: YearMonth): List<TxnRow> {
        val (job, owner) = lock.withLock {
            inflight[m]?.let { it to false } ?: (CompletableDeferred<List<TxnRow>>().also { inflight[m] = it } to true)
        }
        if (!owner) return job.await()
        val d = job as CompletableDeferred<List<TxnRow>>
        try {
            val text = Graph.api.txns(m.toString())
            val rows = parse(text)
            mem[m] = rows
            withContext(Dispatchers.IO) { runCatching { file(m).apply { parentFile?.mkdirs() }.writeText(text) } }
            d.complete(rows)
        } catch (e: Exception) {
            d.completeExceptionally(e)
        } finally {
            lock.withLock { inflight.remove(m) }
        }
        return d.await()
    }

    fun clear() { mem.clear(); runCatching { File(Graph.app.filesDir, "cache").deleteRecursively() } }
}
