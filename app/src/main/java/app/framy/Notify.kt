package app.framy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.provider.Settings
import app.framy.canvas.CanvasLogic
import app.framy.canvas.capped
import app.framy.mail.Logos
import app.framy.ui.MainActivity

object Notify {
    const val PROBLEM_CANVAS = 1
    const val PROBLEM_MAIL = 2
    const val RUNNING = 3
    private const val TOKEN_EXPIRING = 6
    private const val SUMMARY_CANVAS = 4
    private const val SUMMARY_MAIL = 5
    const val MAIL = "mail_v2"
    const val CANVAS = "canvas_v2"
    const val REMINDERS = "reminders_v2"
    const val TOKEN = "token"
    const val RUNNING_CHANNEL = "running"

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        listOf("canvas", "mail", "reminders").forEach(nm::deleteNotificationChannel) // v0.1 channels had no chime; Android never lets a channel's sound change
        val chime = Uri.parse("android.resource://${ctx.packageName}/${R.raw.framy_chime}")
        val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        fun chimed(id: String, name: String, importance: Int) = NotificationChannel(id, name, importance).apply { setSound(chime, audio); enableVibration(true) }
        listOf(
            chimed(CANVAS, "Canvas updates", NotificationManager.IMPORTANCE_DEFAULT),
            chimed(MAIL, "New email", NotificationManager.IMPORTANCE_HIGH),
            chimed(REMINDERS, "Due-date reminders", NotificationManager.IMPORTANCE_HIGH),
            chimed(TOKEN, "Token reminders", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel("problems", "Login problems", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(RUNNING_CHANNEL, "Keeping mail instant", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
        ).forEach(nm::createNotificationChannel)
    }

    /** Android's own settings page for one channel: sound, vibration, or off. */
    fun channelSettings(ctx: Context, channel: String): Intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channel)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun open(ctx: Context, target: String): PendingIntent = PendingIntent.getActivity(
        ctx, target.hashCode(),
        Intent(ctx, MainActivity::class.java).putExtra("open", target).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun post(ctx: Context, id: Int, channel: String, title: String, text: String, target: String, largeIcon: java.io.File? = null, action: Notification.Action? = null) {
        val n = Notification.Builder(ctx, channel).setSmallIcon(R.drawable.ic_notify)
            .apply { action?.let { addAction(it) } }
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .apply { largeIcon?.let { android.graphics.BitmapFactory.decodeFile(it.path) }?.let { setLargeIcon(it) } } // the system UI can't read our private files
            .setContentIntent(open(ctx, target)).setAutoCancel(true).build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(id, n) } catch (e: SecurityException) { /* notifications denied */ }
    }

    fun canvas(ctx: Context, items: List<CanvasItem>) {
        if (FramyApp.visible) return // the open list updates live; no sound while the user is looking
        val courses = Store.canvas.value.courses.associateBy { it.id }
        val (shown, more) = capped(items)
        shown.forEach {
            val course = it.courseId?.let(courses::get)?.code
            post(ctx, "canvas:${it.id}".hashCode(), CANVAS, it.title, listOfNotNull(course, it.preview.ifBlank { null }).joinToString(" · "), "canvas:${it.id}")
        }
        if (more > 0) post(ctx, SUMMARY_CANVAS, CANVAS, "$more more Canvas updates", "Open Framy to see them all.", "tab:canvas")
    }

    fun mail(ctx: Context, items: List<MailItem>) {
        if (FramyApp.visible) return
        val (shown, more) = capped(items)
        shown.forEach {
            val logo = Logos.domainFor(it.fromAddr)?.let { d -> Logos.cached(ctx.filesDir, d) } // never fetch here
            post(ctx, "mail:${it.uid}".hashCode(), MAIL, it.fromName, "${it.subject}\n${it.snippet}", "mail:${it.uid}", logo)
        }
        if (more > 0) post(ctx, SUMMARY_MAIL, MAIL, "$more more emails", "Open Framy to see them all.", "tab:mail")
    }

    fun reminder(ctx: Context, item: PlannerItem, which: String) {
        val course = item.courseId?.let { id -> Store.canvas.value.courses.firstOrNull { it.id == id }?.code }
        val lead = if (which == "3h") "Due in 3 hours" else "Due in 24 hours"
        post(ctx, "planner:${item.key}:$which".hashCode(), REMINDERS, item.title,
            listOfNotNull(course, "$lead (${CanvasLogic.formatDue(item.dueAt)})").joinToString(" · "), "planner:${item.key}")
    }

    fun problem(ctx: Context, id: Int, text: String) =
        post(ctx, id, "problems", "Framy needs attention", text, "settings", action = if (id == PROBLEM_CANVAS) newTokenAction(ctx) else null)

    fun tokenExpiring(ctx: Context) = post(ctx, TOKEN_EXPIRING, TOKEN, "Your Canvas token expires tomorrow",
        "Get a new one so Framy keeps checking Canvas.", "settings", action = newTokenAction(ctx))

    /** Opens the Canvas page where a new token is made. */
    private fun newTokenAction(ctx: Context): Notification.Action {
        val page = Intent(Intent.ACTION_VIEW, Uri.parse(Prefs.canvasBaseUrl + "/profile/settings")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(ctx, 8, page, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(null, "Get a new token", pi).build()
    }

    fun runningNotification(ctx: Context): Notification {
        val hide = PendingIntent.getActivity(ctx, 7, channelSettings(ctx, RUNNING_CHANNEL), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(ctx, RUNNING_CHANNEL)
            .setSmallIcon(R.drawable.ic_notify).setContentTitle("Mail is live")
            .setContentText("Keeps one connection to Gmail open so new mail arrives instantly.")
            .addAction(Notification.Action.Builder(null, "Hide this", hide).build())
            .setContentIntent(open(ctx, "tab:mail")).setOngoing(true).build()
    }
}
