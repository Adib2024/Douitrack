package my.douitrack.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import my.douitrack.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-update from this repo's GitHub Releases (tag vN == versionCode N).
 * Android only installs it over the current app if it's signed with the same key.
 */
object Updater {
    private const val REPO = "Adib2024/Douitrack"
    private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val ALLOWED_PREFIX = "https://github.com/$REPO/releases/download/"

    data class Release(val versionCode: Int, val tag: String, val apkUrl: String, val sizeBytes: Long, val notes: String)

    /**
     * Newest release. The GitHub API allows only 60 calls an hour per network (shared by everyone on the
     * same mobile IP), so when it says 403/429 fall back to the plain releases page, which has no such limit.
     */
    suspend fun latest(): Release? {
        // The releases page has no rate limit, so ask it first; the API (with notes and size) only if it can't answer.
        val viaPage = try { latestFromRedirect() } catch (_: IOException) { null }
        if (viaPage != null) return viaPage
        return latestFromApi()
    }

    /** github.com/…/releases/latest redirects to …/releases/tag/vN; the APK has a fixed name in every release. */
    private suspend fun latestFromRedirect(): Release? = withContext(Dispatchers.IO) {
        val c = (URL("https://github.com/$REPO/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 20_000; instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Douitrack-updater")
        }
        try {
            if (c.responseCode !in 300..399) return@withContext null
            val loc = c.getHeaderField("Location") ?: return@withContext null
            val tag = loc.substringAfterLast("/tag/", "").takeIf { it.startsWith("v") } ?: return@withContext null
            val code = tag.removePrefix("v").toIntOrNull() ?: return@withContext null
            Release(code, tag, "${ALLOWED_PREFIX}$tag/douitrack.apk", 0L, "")
        } finally {
            c.disconnect()
        }
    }

    private suspend fun latestFromApi(): Release? = withContext(Dispatchers.IO) {
        val c = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Douitrack-updater")
        }
        try {
            if (c.responseCode != 200) throw IOException("GitHub HTTP ${c.responseCode}")
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val tag = j.getString("tag_name")
            val code = tag.removePrefix("v").toIntOrNull() ?: return@withContext null
            val assets = j.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk") } ?: return@withContext null
            Release(code, tag, apk.getString("browser_download_url"), apk.optLong("size"), j.optString("body"))
        } finally {
            c.disconnect()
        }
    }

    fun isNewer(r: Release) = r.versionCode > BuildConfig.VERSION_CODE

    suspend fun download(ctx: Context, r: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        require(r.apkUrl.startsWith(ALLOWED_PREFIX)) { "Unexpected download URL" }
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "douitrack-${r.tag}.apk")
        val c = (URL(r.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 60_000; instanceFollowRedirects = true
        }
        try {
            if (c.responseCode != 200) throw IOException("Download HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.sizeBytes
            c.inputStream.use { input ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n); done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceAtMost(1f))
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        out
    }

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** One-time: let Douitrack install its own updates. */
    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
