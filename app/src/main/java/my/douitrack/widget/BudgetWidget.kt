package my.douitrack.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.R
import my.douitrack.ui.MainActivity
import my.douitrack.ui.parseSummary
import my.douitrack.ui.rm
import my.douitrack.ui.rmShort
import my.douitrack.ui.today
import org.json.JSONObject

/** Home screen: left to spend today and this month, from the last summary the app loaded. */
class BudgetWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        render(ctx, mgr, ids)
        // Then fetch fresh numbers (every ~30 min while a widget is on the home screen).
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { runCatching { Graph.refreshSummary() }; render(ctx, mgr, ids) } finally { pending.finish() }
        }
    }

    companion object {
        fun hasWidgets(ctx: Context) =
            AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, BudgetWidget::class.java)).isNotEmpty()

        /** Redraw every Douitrack widget from the cached summary. Cheap; call after any refresh. */
        fun update(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, BudgetWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, mgr, ids)
        }

        private fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_budget)
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            v.setOnClickPendingIntent(R.id.w_add, PendingIntent.getActivity(ctx, 1,
                Intent(ctx, MainActivity::class.java).putExtra(my.douitrack.notif.Reminders.EXTRA_OPEN, "add")
                    .putExtra(my.douitrack.notif.Reminders.EXTRA_METHOD, "Cash").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            val bm = Graph.prefs.language == "ms"
            fun tr(en: String, ms: String) = if (bm) ms else en

            val s = Graph.prefs.cachedSummary?.let { runCatching { parseSummary(JSONObject(it)) }.getOrNull() }
            if (s != null && s.totalBudget > 0) {
                val t = today()
                val daysLeft = t.lengthOfMonth() - t.dayOfMonth + 1
                // Today's share of what was left this morning, minus what's already spent today.
                val leftMorning = s.left + s.today
                val daily = if (leftMorning > 0) leftMorning / daysLeft else 0.0
                val leftToday = daily - s.today
                val stale = s.month != t.toString().take(7)
                v.setTextViewText(R.id.w_today_label, if (leftToday < 0) tr("Over today by", "Terlebih hari ini") else tr("Left today", "Baki hari ini"))
                v.setTextViewText(R.id.w_today, rm(kotlin.math.abs(leftToday)))
                v.setTextViewText(R.id.w_month_label, if (s.left < 0) tr("Over this month", "Lebih bulan ini") else tr("Left this month", "Baki bulan ini"))
                // Same status as the app's hero: on track / spending fast / over.
                val pace = t.dayOfMonth.toDouble() / t.lengthOfMonth()
                val spentFrac = s.totalSpent / s.totalBudget
                val (status, color) = when {
                    s.left < 0 -> tr("Over budget", "Lebih bajet") to 0xFFF87171.toInt()
                    spentFrac > pace + 0.08 -> tr("Spending fast", "Belanja laju") to 0xFFFBBF24.toInt()
                    else -> tr("On track", "Terkawal") to 0xFF5EEAD4.toInt()
                }
                v.setTextViewText(R.id.w_status, status)
                v.setInt(R.id.w_dot, "setColorFilter", color)
                v.setTextViewText(R.id.w_month, rmShort(kotlin.math.abs(s.left)))
                v.setTextViewText(R.id.w_sub, when {
                    stale -> tr("Open Douitrack to start the new month", "Buka Douitrack untuk mula bulan baru")
                    s.today > 0 -> tr("Spent ${rm(s.today)} today · ≈ ${rm(daily)} a day", "Belanja ${rm(s.today)} hari ini · ≈ ${rm(daily)} sehari")
                    else -> tr("Nothing spent today · ≈ ${rm(daily)} a day", "Belum belanja hari ini · ≈ ${rm(daily)} sehari")
                })
                val frac = (s.totalSpent / s.totalBudget).coerceIn(0.0, 1.0)
                val over = s.left < 0
                v.setViewVisibility(R.id.w_bar, if (over) View.GONE else View.VISIBLE)
                v.setViewVisibility(R.id.w_bar_over, if (over) View.VISIBLE else View.GONE)
                v.setProgressBar(R.id.w_bar, 1000, (frac * 1000).toInt(), false)
                v.setTextViewText(R.id.w_foot, tr("Spent ${rm(s.totalSpent)} of ${rmShort(s.totalBudget)} · $daysLeft day${if (daysLeft == 1) "" else "s"} left",
                    "Belanja ${rm(s.totalSpent)} daripada ${rmShort(s.totalBudget)} · $daysLeft hari lagi"))
            }
            mgr.updateAppWidget(ids, v)
        }
    }
}
