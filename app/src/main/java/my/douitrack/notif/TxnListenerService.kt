package my.douitrack.notif

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.launch
import my.douitrack.Graph
import my.douitrack.data.LocalTxn
import my.douitrack.data.RawLog
import my.douitrack.data.SeenPackage
import my.douitrack.parser.NotificationParser
import my.douitrack.parser.Notif
import my.douitrack.parser.ParseResult
import my.douitrack.work.UploadWorker

class TxnListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (sbn.packageName == packageName) return
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
            ?: lines
        val notif = Notif(sbn.packageName, title, text, sbn.postTime)

        Graph.scope.launch { handle(notif) }
    }

    private suspend fun handle(n: Notif) {
        val db = Graph.db
        when (val r = Graph.parser().parse(n)) {
            ParseResult.NotWhitelisted -> {
                // Discovery mode: remember the package name only — never the text.
                if (Graph.prefs.discovery) {
                    val full = listOfNotNull(n.title, n.text).joinToString(" ")
                    val hasAmount = !NotificationParser.isSensitive(full) && NotificationParser.parseAmount(full) != null
                    val old = db.seen().get(n.packageName)
                    db.seen().upsert(
                        SeenPackage(n.packageName, n.postedAt, (old?.count ?: 0) + 1, hasAmount || old?.hadAmount == true)
                    )
                }
            }
            ParseResult.Sensitive -> {
                // Secret (OTP/TAC/PIN...): log that it happened, nothing else.
                db.rawLog().insert(RawLog(postedAt = n.postedAt, pkg = n.packageName, title = null, text = null, result = "DROPPED: looked like OTP/TAC/PIN"))
            }
            is ParseResult.Skipped -> {
                db.rawLog().insert(RawLog(postedAt = n.postedAt, pkg = n.packageName, title = n.title, text = n.text, result = "SKIPPED: ${r.reason}"))
            }
            is ParseResult.Expense -> {
                val t = r.txn
                val inserted = db.txns().insertIgnore(
                    LocalTxn(id = t.id, date = t.date, amount = t.amount, merchant = t.merchant,
                        category = t.category, source = t.source, raw = t.raw)
                ) != -1L
                val desc = "RM%.2f · %s · %s · %s%s".format(t.amount, t.merchant ?: "?", t.category, t.source,
                    if (inserted) "" else " (duplicate)")
                db.rawLog().insert(RawLog(postedAt = n.postedAt, pkg = n.packageName, title = n.title, text = n.text, result = desc, txnId = t.id))
                if (inserted) UploadWorker.enqueue(applicationContext)
            }
        }
        db.rawLog().prune()
    }
}
