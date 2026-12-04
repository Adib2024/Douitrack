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
import my.douitrack.work.WalletCheckWorker

class TxnListenerService : NotificationListenerService() {
    private companion object {
        const val WINDOW = 5 * 60_000L
        /** Chat/mail apps: RM amounts there are conversations, not payments. Never suggested. */
        val NOT_PAYMENT_APPS = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.google.android.apps.messaging",
            "com.samsung.android.messaging", "com.google.android.gm", "com.facebook.orca", "com.instagram.android",
            "com.microsoft.office.outlook", "com.facebook.katana", "com.twitter.android", "com.zhiliaoapp.musically",
        )
        val WALLET_HINT = Regex("pa(y|id|yment)|transaction|points?|\\bqr\\b|bayar|berjaya|success", RegexOption.IGNORE_CASE)
    }

    private fun isSamsungWallet(pkg: String) =
        Graph.prefs.sources.any { it.packageName == pkg && it.bank == my.douitrack.parser.Bank.SAMSUNG_WALLET }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // (Re)connected — e.g. after an app update or Samsung stopping us. Payment alerts that arrived
        // meanwhile may still be in the notification shade: read them; ones we already have are skipped.
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        Graph.scope.launch { active.mapNotNull { toNotif(it) }.forEach { handle(it, rescan = true) } }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        // Ask Android to bind us again instead of silently staying off.
        runCatching { requestRebind(android.content.ComponentName(this, TxnListenerService::class.java)) }
    }

    private fun toNotif(sbn: StatusBarNotification): Notif? {
        val n = sbn.notification ?: return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (sbn.packageName == packageName) return null
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: lines
        return Notif(sbn.packageName, title, text, sbn.postTime)
    }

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

    private suspend fun handle(n: Notif, rescan: Boolean = false) {
        val db = Graph.db
        val r = Graph.parser().parse(n)
        // A re-read after reconnecting only adds payments we don't have yet, silently.
        if (rescan && (r !is ParseResult.Expense || db.txns().count(r.txn.id) > 0)) return
        // Samsung Wallet QR payments get no MAE notification. If Samsung Wallet itself posts
        // something payment-like that we couldn't turn into a txn, check back in 2 minutes.
        if (r !is ParseResult.Expense && r != ParseResult.NotWhitelisted && isSamsungWallet(n.packageName) &&
            WALLET_HINT.containsMatchIn(listOfNotNull(n.title, n.text).joinToString(" "))
        ) WalletCheckWorker.schedule(applicationContext, n.postedAt)
        when (r) {
            ParseResult.NotWhitelisted -> {
                // Remember the package name only — never the text. Apps that show RM amounts become
                // "Track this app?" suggestions; discovery mode also records everything else.
                val full = listOfNotNull(n.title, n.text).joinToString(" ")
                val hasAmount = !NotificationParser.isSensitive(full) && NotificationParser.parseMoney(full) != null
                if (Graph.prefs.discovery || (hasAmount && n.packageName !in NOT_PAYMENT_APPS)) {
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
                // One payment can notify twice from different apps (e.g. Samsung Wallet + Maybank card alert,
                // Setel + card). Same amount from another source within 5 min = same payment; keep the first.
                val other = db.txns().sameAmountBetween(t.amount, n.postedAt - WINDOW, n.postedAt + WINDOW)
                    .firstOrNull { it.id != t.id && it.source != t.source }
                val inserted = other == null && db.txns().insertIgnore(
                    LocalTxn(id = t.id, date = t.date, amount = t.amount, merchant = t.merchant,
                        category = t.category, source = t.source, raw = t.raw, createdAt = n.postedAt,
                        currency = t.currency.takeIf { it != "MYR" }, foreignAmount = t.foreignAmount)
                ) != -1L
                val dupNote = when {
                    other != null -> " (duplicate of ${other.source} ${other.merchant ?: ""})"
                    !inserted -> " (duplicate)"
                    else -> ""
                }
                val desc = "RM%.2f · %s · %s · %s%s".format(t.amount, t.merchant ?: "?", t.category, t.source, dupNote)
                db.rawLog().insert(RawLog(postedAt = n.postedAt, pkg = n.packageName, title = n.title, text = n.text, result = desc, txnId = t.id))
                if (inserted) UploadWorker.enqueue(applicationContext)
            }
        }
        db.rawLog().prune()
    }
}
