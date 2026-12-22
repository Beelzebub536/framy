package app.framy

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import app.framy.canvas.CanvasApi
import app.framy.canvas.CanvasException
import app.framy.canvas.CanvasLogic
import app.framy.canvas.Fail
import app.framy.canvas.TokenExpiry
import app.framy.mail.MailService

/** The ~10-minute heartbeat: checks mail and Canvas, fires reminders. */
object Tick {
    // Inexact alarms fire within [interval, 1.75 x interval]; 6 min lands each tick at ~6-10.5 min (spec: ~10).
    private const val INTERVAL = 6 * 60_000L

    fun arm(ctx: Context) {
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, TickReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + INTERVAL, pi)
    }

    /** Blocking; call off the main thread. Never throws. */
    @Synchronized fun run(ctx: Context) {
        Trail.tick(ctx)
        if (ctx.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork == null) { Trail.add("check skipped: offline"); return } // keep the radio and CPU idle
        val mail = if (!MailService.configured()) "off" else try { MailService.poll(ctx); "ok" } catch (e: Exception) { "failed (${e.javaClass.simpleName})" }
        val canvas = if (!Secrets.has("canvasToken")) "off" else try { pollCanvas(ctx); "ok" } catch (e: Exception) { "failed (${e.javaClass.simpleName})" }
        Trail.add("check: mail $mail, canvas $canvas")
        try { Updates.daily(ctx) } catch (e: Exception) { Trail.add("update check failed (${e.javaClass.simpleName})") }
    }

    private fun pollCanvas(ctx: Context) {
        if (!Secrets.has("canvasToken") || Store.canvas.value.tokenRejected) return
        val now = System.currentTimeMillis()
        try {
            val courses = CanvasApi.courses()
            val activity = CanvasApi.activity()
            val planner = try { CanvasApi.planner(now) } catch (e: CanvasException) { if (e.fail is Fail.TokenRejected) throw e; Store.canvas.value.planner }
            val before = Store.canvas.value
            val active = courses.map { it.id }.toSet()
            val fresh = CanvasLogic.toNotify(activity, before.seen, active, firstRun = !before.firstRunDone)
            val reminders = CanvasLogic.dueReminders(planner, before.remindersSent, before.done, now)
            Store.updateCanvas { s ->
                val known = s.items.associateBy { it.id }
                s.copy(
                    courses = courses,
                    items = (activity.map { a -> known[a.id]?.let { a.copy(read = it.read) } ?: a } + s.items.filter { it.id !in activity.map { a -> a.id }.toSet() })
                        .filter { it.courseId == null || it.courseId in active },
                    planner = planner,
                    seen = (s.seen + activity.map { it.id }).toList().takeLast(1000).toSet(),
                    remindersSent = s.remindersSent + reminders.map { "${it.first.key}:${it.second}" },
                    firstRunDone = true,
                )
            }
            Notify.canvas(ctx, fresh)
            reminders.forEach { (item, which) -> Notify.reminder(ctx, item, which) }
            if (!Store.canvas.value.tokenExpiryLooked) lookUpTokenExpiry() // once; covers tokens saved before v0.2
            val c = Store.canvas.value
            if (CanvasLogic.tokenReminderDue(c.tokenExpiresAt, c.tokenReminded, now)) {
                Notify.tokenExpiring(ctx)
                Store.updateCanvas { it.copy(tokenReminded = true) }
            }
        } catch (e: CanvasException) {
            if (e.fail is Fail.TokenRejected) {
                Store.updateCanvas { it.copy(tokenRejected = true) }
                Notify.problem(ctx, Notify.PROBLEM_CANVAS, "Canvas token rejected. Paste a new one in Settings.")
            } else throw e // Tick.run logs it to the Trail
        }
    }
}

/** Blocking. Asks Canvas when the saved token expires and records the answer (or that Canvas wouldn't say). */
fun lookUpTokenExpiry() {
    val e = CanvasApi.tokenExpiry()
    Store.updateCanvas {
        when (e) {
            is TokenExpiry.At -> it.copy(tokenExpiresAt = e.ms, tokenNeverExpires = false, tokenExpiryLooked = true)
            TokenExpiry.Never -> it.copy(tokenExpiresAt = null, tokenNeverExpires = true, tokenExpiryLooked = true)
            TokenExpiry.Unknown -> it.copy(tokenExpiryLooked = true)
        }
    }
}

class TickReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Tick.arm(ctx.applicationContext) // re-arm first: a stuck tick must never stop the heartbeat
        val pending = goAsync()
        val wl = ctx.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "framy:tick").apply { acquire(55_000) }
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        val finish = { if (done.compareAndSet(false, true)) { if (wl.isHeld) wl.release(); pending.finish() } }
        // Android kills an app whose broadcast runs past ~60 s. Let go at 50 s: a slow check carries on (or resumes later) instead.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(finish, 50_000)
        Thread { try { Tick.run(ctx.applicationContext) } finally { finish() } }.start()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return // ignore spoofed broadcasts
        Tick.arm(ctx.applicationContext)
    }
}
