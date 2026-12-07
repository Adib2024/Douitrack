package my.douitrack.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import my.douitrack.BuildConfig
import my.douitrack.data.LocalTxn
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiException(val code: Int, message: String) : IOException(message)

/** Talks only to our Edge Functions with the personal bearer token. No Supabase keys in the app. */
class Api(private val token: () -> String) {

    private suspend fun call(method: String, path: String, body: String? = null): String = withContext(Dispatchers.IO) {
        val t = token()
        if (t.isBlank()) throw ApiException(401, "No ingest token set (Settings)")
        val conn = (URL("${BuildConfig.FUNCTIONS_URL}/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") setRequestProperty("X-HTTP-Method-Override", "PATCH")
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $t")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()?.ifBlank { null } ?: text.take(200)
                throw ApiException(code, "HTTP $code: $msg")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    /**
     * The server only needs the wording (for display and matching), not card / account / reference numbers:
     * "ending 4059" -> "ending ••••". Money amounts ("RM 1,234.50", "USD 21.60") are left alone.
     */
    internal fun maskDigits(raw: String): String =
        Regex("(?<![\\d.,/-])(?<!RM\\s)(?<!RM)(?<![A-Z]{3}\\s)\\d{4,}(?![\\d.,/-]\\d)").replace(raw) { "•".repeat(it.value.length.coerceAtMost(8)) }

    /** Returns id -> category as decided by the server. */
    suspend fun ingest(txns: List<LocalTxn>): Map<String, String> {
        val arr = JSONArray()
        txns.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id); put("date", t.date); put("amount", t.amount)
                put("merchant", t.merchant ?: JSONObject.NULL); put("category", t.category)
                put("source", t.source ?: JSONObject.NULL); put("note", t.note ?: JSONObject.NULL)
                put("origin", t.origin); put("raw", t.raw?.let(::maskDigits) ?: JSONObject.NULL)
                if (t.currency != null && t.foreignAmount != null) { put("currency", t.currency); put("foreign_amount", t.foreignAmount) }
            })
        }
        val res = JSONObject(call("POST", "ingest-txn", arr.toString()))
        val cats = res.optJSONArray("categories") ?: JSONArray()
        return (0 until cats.length()).associate { i ->
            val o = cats.getJSONObject(i); o.getString("id") to o.getString("category")
        }
    }

    suspend fun updateTxn(id: String, category: String? = null, note: String? = null, amount: Double? = null, always: Boolean = false, source: String? = null, merchant: String? = null, date: String? = null): JSONObject {
        val body = JSONObject().apply {
            put("id", id)
            category?.let { put("category", it) }
            note?.let { put("note", it) }
            amount?.let { put("amount", it) }
            source?.let { put("source", it) }
            merchant?.let { put("merchant", it) }
            date?.let { put("date", it) }
            put("always", always)
        }
        return JSONObject(call("PATCH", "update-txn", body.toString()))
    }

    suspend fun deleteTxn(id: String) {
        call("DELETE", "update-txn?id=" + URLEncoder.encode(id, "UTF-8"))
    }

    suspend fun summary(): String = call("GET", "summary")

    /** Replace this person's budget: income, lines (in order) and category -> line mapping. */
    suspend fun saveBudget(income: Double?, lines: List<Pair<String, Double>>, categories: List<Triple<String, String?, Boolean>>) {
        val body = JSONObject().apply {
            put("income", income ?: JSONObject.NULL)
            put("lines", JSONArray().apply { lines.forEach { (n, m) -> put(JSONObject().put("line", n).put("monthly", m)) } })
            put("categories", JSONArray().apply {
                categories.forEach { (c, l, custom) -> put(JSONObject().put("category", c).put("line", l ?: JSONObject.NULL).put("custom", custom)) }
            })
        }
        call("PUT", "budget", body.toString())
    }

    // ── Instalments
    suspend fun splitInstalments(id: String, parts: Int) {
        call("POST", "instalment", JSONObject().put("id", id).put("parts", parts).toString())
    }
    suspend fun instalments(): String = call("GET", "instalment")
    suspend fun undoInstalments(planId: String) { call("DELETE", "instalment?plan=" + URLEncoder.encode(planId, "UTF-8")) }

    // ── Accounts & split bills
    suspend fun accounts(): String = call("GET", "accounts")
    suspend fun accountsOp(body: JSONObject): JSONObject = JSONObject(call("POST", "accounts", body.toString()))
    suspend fun splits(): String = call("GET", "splits")
    suspend fun splitsOp(body: JSONObject): JSONObject = JSONObject(call("POST", "splits", body.toString()))

    // ── Plan tab: goals & items
    suspend fun plan(): String = call("GET", "plan")
    suspend fun planOp(body: JSONObject): JSONObject = JSONObject(call("POST", "plan", body.toString()))

    suspend fun txns(month: String): String = call("GET", "txns?month=" + URLEncoder.encode(month, "UTF-8"))
    /** Search every month (newest first, up to 200). */
    suspend fun searchTxns(q: String): String = call("GET", "txns?q=" + URLEncoder.encode(q, "UTF-8"))
}
