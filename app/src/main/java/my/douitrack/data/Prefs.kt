package my.douitrack.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import my.douitrack.parser.Bank
import my.douitrack.parser.SourceApp
import my.douitrack.parser.Sources

class Prefs(context: Context) {
    private val plain: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val secure: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    var token: String
        get() = secure.getString("ingest_token", "") ?: ""
        set(v) = secure.edit().putString("ingest_token", v.trim()).apply()

    /** Whitelist: "package|BANK|1" per line. */
    var sources: List<SourceApp>
        get() {
            val s = plain.getString("sources", null) ?: return Sources.DEFAULT
            return s.lines().mapNotNull { line ->
                val p = line.split("|")
                if (p.size < 3) return@mapNotNull null
                val bank = runCatching { Bank.valueOf(p[1]) }.getOrDefault(Bank.GENERIC)
                SourceApp(p[0], bank, p[2] == "1", p.getOrNull(3)?.ifBlank { null })
            }
        }
        set(v) = plain.edit().putString(
            "sources", v.joinToString("\n") { "${it.packageName}|${it.bank.name}|${if (it.enabled) 1 else 0}|${it.label.orEmpty().replace("|", " ")}" }
        ).apply()

    /** Adds newly introduced default sources to a saved whitelist (keeps user edits). */
    fun migrateSources() {
        val v = plain.getInt("sources_v", 1)
        if (v >= 2) return
        if (plain.contains("sources")) {
            val saved = sources
            val missing = Sources.DEFAULT.filter { d -> saved.none { it.packageName == d.packageName } }
            // v2: TNG + Samsung Wallet tracked by default
            sources = saved.map { if (it.bank == Bank.TNG) it.copy(enabled = true) else it } + missing
        }
        plain.edit().putInt("sources_v", 2).apply()
    }

    /** Packages the user said "no" to in the "Track this app?" suggestion. */
    var dismissedSuggestions: Set<String>
        get() = plain.getStringSet("dismissed_suggestions", emptySet()) ?: emptySet()
        set(v) = plain.edit().putStringSet("dismissed_suggestions", v).apply()

    var ownNames: List<String>
        get() = (plain.getString("own_names", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }
        set(v) = plain.edit().putString("own_names", v.joinToString(",")).apply()

    var discovery: Boolean
        get() = plain.getBoolean("discovery", false)
        set(v) = plain.edit().putBoolean("discovery", v).apply()

    var onboarded: Boolean
        get() = plain.getBoolean("onboarded", false)
        set(v) = plain.edit().putBoolean("onboarded", v).apply()

    var cachedSummary: String?
        get() = plain.getString("summary", null)
        set(v) = plain.edit().putString("summary", v).apply()

    /** What you last paid with at each shop ("kopi saigon" -> "Maybank CC"), newest last, max 300. */
    private fun shopKey(merchant: String) = merchant.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    fun paidWithFor(merchant: String?): String? {
        val k = merchant?.let(::shopKey)?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { org.json.JSONObject(plain.getString("paid_with_by_shop", "{}")!!).optString(k).ifEmpty { null } }.getOrNull()
    }
    fun rememberPaidWith(merchant: String?, source: String?) {
        val k = merchant?.let(::shopKey)?.takeIf { it.isNotEmpty() } ?: return
        if (source.isNullOrBlank() || source == "Screenshot") return
        val j = runCatching { org.json.JSONObject(plain.getString("paid_with_by_shop", "{}")!!) }.getOrDefault(org.json.JSONObject())
        j.remove(k); j.put(k, source)
        while (j.length() > 300) j.remove(j.keys().next())
        plain.edit().putString("paid_with_by_shop", j.toString()).apply()
    }

    /** Payments you marked "Looks right" in Check these (newest last, max 500). */
    val reviewedIds: Set<String> get() = plain.getString("reviewed_ids", "")!!.split('\n').filter { it.isNotEmpty() }.toSet()
    fun markReviewed(id: String) {
        val all = (plain.getString("reviewed_ids", "")!!.split('\n').filter { it.isNotEmpty() && it != id } + id).takeLast(500)
        plain.edit().putString("reviewed_ids", all.joinToString("\n")).apply()
    }

    /** Nudge after Samsung Wallet payments that MAE doesn't notify about. */
    var walletReminder: Boolean
        get() = plain.getBoolean("wallet_reminder", true)
        set(v) = plain.edit().putBoolean("wallet_reminder", v).apply()

    /** 9 pm daily check-in. */
    var eveningReminder: Boolean
        get() = plain.getBoolean("evening_reminder", true)
        set(v) = plain.edit().putBoolean("evening_reminder", v).apply()

    var askedNotifPermission: Boolean
        get() = plain.getBoolean("asked_notif_perm", false)
        set(v) = plain.edit().putBoolean("asked_notif_perm", v).apply()

    var budgetSetupDismissed: Boolean
        get() = plain.getBoolean("budget_setup_dismissed", false)
        set(v) = plain.edit().putBoolean("budget_setup_dismissed", v).apply()

    /** Payment apps were picked in onboarding / Settings (grid picker). */
    var appsChosen: Boolean
        get() = plain.getBoolean("apps_chosen", false)
        set(v) = plain.edit().putBoolean("apps_chosen", v).apply()

    /** "system" | "light" | "dark" */
    /** Active coach nudges (budget 80% / 100%, a heavy day). */
    var coach: Boolean
        get() = plain.getBoolean("coach", true)
        set(v) = plain.edit().putBoolean("coach", v).apply()

    /** Coach nudges already sent ("2026-12:line:Makan:80"), so none repeats. */
    var coachSent: Set<String>
        get() = plain.getStringSet("coach_sent", emptySet())?.toSet() ?: emptySet()
        set(v) = plain.edit().putStringSet("coach_sent", v.toSet()).apply()

    /** When a payment app's notification was last read (any result), to spot tracking that silently stopped. */
    var lastSourceNotif: Long
        get() = plain.getLong("last_source_notif", 0L)
        set(v) = plain.edit().putLong("last_source_notif", v).apply()

    /** lastSourceNotif value we already warned about, so one gap gives one warning. */
    var staleWarnedFor: Long
        get() = plain.getLong("stale_warned_for", -1L)
        set(v) = plain.edit().putLong("stale_warned_for", v).apply()

    /** 1st of the month: "November wrapped" notification. */
    var monthlyReport: Boolean
        get() = plain.getBoolean("monthly_report", true)
        set(v) = plain.edit().putBoolean("monthly_report", v).apply()

    /** "2026-11" once that month's report was notified. */
    var lastMonthlyNotified: String?
        get() = plain.getString("last_monthly_notified", null)
        set(v) = plain.edit().putString("last_monthly_notified", v).apply()

    var weeklySummary: Boolean
        get() = plain.getBoolean("weekly_summary", true)
        set(v) = plain.edit().putBoolean("weekly_summary", v).apply()

    var cachedPlan: String?
        get() = plain.getString("plan", null)
        set(v) = plain.edit().putString("plan", v).apply()

    /** "en" | "ms" */
    var language: String
        get() = plain.getString("language", "en") ?: "en"
        set(v) = plain.edit().putString("language", v).apply()

    var themeMode: String
        get() = plain.getString("theme_mode", "system") ?: "system"
        set(v) = plain.edit().putString("theme_mode", v).apply()

    var appLock: Boolean
        get() = plain.getBoolean("app_lock", false)
        set(v) = plain.edit().putBoolean("app_lock", v).apply()

    var lastNotifiedUpdate: String?
        get() = plain.getString("last_notified_update", null)
        set(v) = plain.edit().putString("last_notified_update", v).apply()

    var lastUpdateCheck: Long
        get() = plain.getLong("last_update_check", 0L)
        set(v) = plain.edit().putLong("last_update_check", v).apply()

    var lastUploadError: String?
        get() = plain.getString("last_upload_error", null)
        set(v) = plain.edit().putString("last_upload_error", v).apply()
}
