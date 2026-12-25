package my.douitrack

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import my.douitrack.data.AppDb
import my.douitrack.data.Prefs
import my.douitrack.data.RuleEntity
import my.douitrack.net.Api
import my.douitrack.parser.CategoryRules
import my.douitrack.parser.NotificationParser
import my.douitrack.parser.Rule
import my.douitrack.work.UploadWorker
import org.json.JSONObject

class DouitrackApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        UploadWorker.schedulePeriodic(this)
        UploadWorker.enqueue(this)
        my.douitrack.notif.Reminders.ensureChannel(this)
        my.douitrack.work.EveningWorker.schedule(this)
        my.douitrack.work.UpdateCheckWorker.schedule(this)
        my.douitrack.work.WeeklyWorker.schedule(this)
        my.douitrack.work.MonthlyWorker.schedule(this)
        my.douitrack.work.TrackingWatchWorker.schedule(this)
    }
}

/** Tiny service locator — single-user personal app, no DI framework needed. */
object Graph {
    lateinit var app: Application; private set
    lateinit var db: AppDb; private set
    lateinit var prefs: Prefs; private set
    lateinit var api: Api; private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val parserLock = Mutex()
    @Volatile private var parser: NotificationParser? = null

    fun init(app: Application) {
        this.app = app
        db = AppDb.build(app)
        prefs = Prefs(app)
        prefs.migrateSources()
        api = Api { prefs.token }
        scope.launch {
            if (db.rules().count() == 0) {
                db.rules().upsertAll(CategoryRules.DEFAULT_RULES.map { RuleEntity(it.keyword, it.category) })
            }
        }
    }

    /** Parser built from current whitelist, own names and rules. Rebuilt after settings change. */
    suspend fun parser(): NotificationParser = parser ?: parserLock.withLock {
        parser ?: NotificationParser(
            sources = prefs.sources,
            rules = CategoryRules(db.rules().all().map { Rule(it.keyword, it.category) }
                .ifEmpty { CategoryRules.DEFAULT_RULES }),
            ownNames = prefs.ownNames,
        ).also { parser = it }
    }

    fun invalidateParser() { parser = null }

    /** Fetch summary; also syncs rules from the server. Returns the raw JSON. */
    suspend fun refreshSummary(): JSONObject {
        val text = api.summary()
        prefs.cachedSummary = text
        runCatching { my.douitrack.widget.BudgetWidget.update(app) }
        val json = JSONObject(text)
        runCatching { my.douitrack.notif.Coach.check(app, my.douitrack.ui.parseSummary(json)) }
        json.optJSONArray("rules")?.let { arr ->
            val rules = (0 until arr.length()).map {
                val o = arr.getJSONObject(it); RuleEntity(o.getString("keyword"), o.getString("category"))
            }
            if (rules.isNotEmpty()) { db.rules().replaceAll(rules); invalidateParser() }
        }
        return json
    }
}
