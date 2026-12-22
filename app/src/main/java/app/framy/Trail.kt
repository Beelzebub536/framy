package app.framy

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A small on-phone log of checks, gaps and why Android stopped Framy. Never holds mail, names or tokens. */
object Trail {
    private const val MAX_LINES = 300 // ~1 day of ticks
    private lateinit var file: File
    private val fmt = SimpleDateFormat("d MMM HH:mm", Locale.ENGLISH)

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "trail.log")
        val sp = ctx.getSharedPreferences("trail", Context.MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 30) {
            val seen = sp.getLong("exitSeen", 0)
            val exits = ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 5)
                .filter { it.timestamp > seen }.sortedBy { it.timestamp }
            exits.forEach { add("stopped: ${reason(it.reason)}${it.description?.let { d -> " ($d)" } ?: ""}", it.timestamp) }
            exits.maxOfOrNull { it.timestamp }?.let { sp.edit().putLong("exitSeen", it).apply() }
        }
        add("started")
    }

    /** Called at the start of each tick: a long silence means the alarms were cancelled or delayed. */
    fun tick(ctx: Context) {
        val sp = ctx.getSharedPreferences("trail", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = sp.getLong("lastTick", 0)
        if (last > 0 && now - last > 30 * 60_000) add("no check for ${(now - last) / 60_000} min")
        sp.edit().putLong("lastTick", now).apply()
    }

    @Synchronized fun add(msg: String, at: Long = System.currentTimeMillis()) = try {
        val lines = (if (file.exists()) file.readLines() else emptyList()) + "${fmt.format(Date(at))}  $msg"
        file.writeText(lines.takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
    } catch (_: Exception) {}

    fun read(): List<String> = try { file.readLines().reversed() } catch (_: Exception) { emptyList() }

    fun reason(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_USER_REQUESTED -> "force-stopped (swiped away, Phone Master, or Settings)"
        ApplicationExitInfo.REASON_USER_STOPPED -> "stopped by the user"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "phone ran low on memory"
        ApplicationExitInfo.REASON_SIGNALED -> "killed by the system (battery saver or cleaner)"
        ApplicationExitInfo.REASON_FREEZER -> "frozen by the system"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too much battery or CPU"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed"
        ApplicationExitInfo.REASON_ANR -> "froze (not responding)"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "updated"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed"
        ApplicationExitInfo.REASON_EXIT_SELF -> "closed itself"
        else -> "other ($r)"
    }
}
