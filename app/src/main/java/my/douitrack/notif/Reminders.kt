package my.douitrack.notif

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import my.douitrack.R
import my.douitrack.ui.MainActivity

/** Douitrack's own notifications: Samsung Wallet nudge + evening check-in. */
object Reminders {
    private const val CHANNEL = "reminders"
    private const val CHANNEL_UPDATES = "updates"
    private const val ID_UPDATE = 1003
    const val EXTRA_OPEN = "open"            // "add"
    const val EXTRA_METHOD = "method"        // preselected "Paid with"
    private const val ID_WALLET = 1001
    private const val ID_EVENING = 1002
    private const val ID_INSTALMENT = 1004
    private const val ID_WEEKLY = 1005
    private const val ID_MONTHLY = 1006
    private const val ID_STALE = 1007
    private const val ID_COACH = 1008
    const val EXTRA_MONTH = "month"          // "2026-11" for the report

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Nudges to add payments Douitrack can't see (Samsung Wallet QR, cash)"
                    }
                )
            }
            if (nm.getNotificationChannel(CHANNEL_UPDATES) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_UPDATES, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "When a new version of Douitrack is ready"
                    }
                )
            }
        }
    }

    fun canPost(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun addIntent(ctx: Context, method: String, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, requestCode,
            Intent(ctx, MainActivity::class.java)
                .putExtra(EXTRA_OPEN, "add").putExtra(EXTRA_METHOD, method)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    @android.annotation.SuppressLint("MissingPermission") // checked by canPost()
    private fun post(ctx: Context, id: Int, title: String, text: String, method: String?) {
        if (!canPost(ctx)) return
        ensureChannel(ctx)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_douitrack)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(if (method != null) addIntent(ctx, method, id) else PendingIntent.getActivity(
                ctx, id, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, n)
    }

    /** "Douitrack v35 is ready" -> opens Home and checks for the update straight away. */
    @android.annotation.SuppressLint("MissingPermission") // checked by canPost()
    fun update(ctx: Context, tag: String) {
        if (!canPost(ctx)) return
        ensureChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, ID_UPDATE,
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN, "update")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_douitrack)
            .setContentTitle("Douitrack $tag is ready")
            .setContentText("Tap to update — takes a few seconds.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(ID_UPDATE, n)
    }

    fun instalmentDue(ctx: Context, what: String, part: Int, parts: Int, amount: String) = post(
        ctx, ID_INSTALMENT, "$what · part $part of $parts due tomorrow",
        "$amount will be charged — make sure there's enough in your account.", null,
    )

    /** Opens the week screen. */
    @android.annotation.SuppressLint("MissingPermission")
    fun weekly(ctx: Context, total: String, text: String) {
        if (!canPost(ctx)) return
        ensureChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, ID_WEEKLY,
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN, "weekly").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationManagerCompat.from(ctx).notify(ID_WEEKLY, NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_douitrack).setContentTitle("Your week: $total").setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).build())
    }

    /** "November wrapped: RM 1,234.00" -> opens that month's report. */
    @android.annotation.SuppressLint("MissingPermission")
    fun monthly(ctx: Context, month: String, title: String, text: String) {
        if (!canPost(ctx)) return
        ensureChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, ID_MONTHLY,
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN, "report").putExtra(EXTRA_MONTH, month)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationManagerCompat.from(ctx).notify(ID_MONTHLY, NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_douitrack).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).build())
    }

    /** Nothing read from any payment app for a long time: probably Android stopped us. */
    @android.annotation.SuppressLint("MissingPermission")
    fun trackingStopped(ctx: Context, since: String) {
        if (!canPost(ctx)) return
        ensureChannel(ctx)
        val pi = PendingIntent.getActivity(
            ctx, ID_STALE,
            Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN, "home").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val bm = my.douitrack.Graph.prefs.language == "ms"
        val title = if (bm) "Douitrack mungkin dah berhenti menjejak" else "Douitrack may have stopped tracking"
        val text = if (bm) "Tiada notifikasi bayaran dibaca sejak $since. Ketik untuk semak, dan tambah bayaran yang tertinggal."
            else "No payment alerts read since $since. Tap to check, and add anything you paid."
        NotificationManagerCompat.from(ctx).notify(ID_STALE, NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_douitrack).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).build())
    }

    fun walletNudge(ctx: Context) = post(
        ctx, ID_WALLET, "Paid with Samsung Wallet?",
        "MAE doesn't notify for Samsung Wallet QR payments. Tap to add the amount.", "QR",
    )

    fun evening(ctx: Context, tracked: String, text: String) = post(
        ctx, ID_EVENING, if (my.douitrack.Graph.prefs.language == "ms") "Hari ini: $tracked" else "Today: $tracked", text, "QR",
    )

    /** Coach nudge — opens the app. */
    fun coach(ctx: Context, title: String, text: String) = post(ctx, ID_COACH, title, text, null)
}
