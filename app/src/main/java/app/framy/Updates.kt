package app.framy

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Daily check for a newer GitHub release (through the Worker, which counts it) and one-tap install. */
object Updates {
    data class Release(val version: String, val apk: String, val notes: String)

    private const val DAY = 24 * 60 * 60_000L
    private const val APK_PREFIX = "https://github.com/Beelzebub536/framy/releases/download/"

    /** "0.4.0" > "0.3.10-dev"? Compares the numbers only. */
    fun newer(candidate: String, current: String): Boolean {
        fun nums(v: String) = v.split('.', '-').mapNotNull { it.toIntOrNull() }
        val a = nums(candidate); val b = nums(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun parse(json: String): Release? = try {
        val o = JSONObject(json)
        Release(o.getString("version"), o.getString("apk"), o.optString("notes")).takeIf { it.apk.startsWith(APK_PREFIX) }
    } catch (e: Exception) { null }

    /** Blocking. Null = up to date (or the check failed). `auto` = the once-a-day check that the Worker counts. */
    fun check(auto: Boolean): Release? {
        if (BuildConfig.CHAT_URL.isBlank()) return null
        val c = URL(BuildConfig.CHAT_URL.trimEnd('/') + "/update" + if (auto) "?auto=1" else "").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        return try {
            if (c.responseCode != 200) null
            else c.inputStream.bufferedReader().use { it.readText() }.let { body ->
                runCatching { Prefs.chatOpen = JSONObject(body).optBoolean("chat") }
                parse(body)?.takeIf { newer(it.version, BuildConfig.VERSION_NAME) }
            }
        } finally { c.disconnect() }
    }

    /** Called from each tick; does the network call at most once a day and notifies once per version. */
    fun daily(ctx: Context) {
        val sp = ctx.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - sp.getLong("checkedAt", 0) < DAY) return
        sp.edit().putLong("checkedAt", now).apply()
        val r = check(auto = true) ?: return
        if (sp.getString("notified", null) != r.version) {
            Notify.update(ctx, r.version)
            sp.edit().putString("notified", r.version).apply()
        }
    }

    /** Blocking. Downloads the APK into the app's cache. Android refuses it unless it is signed with Framy's key. */
    fun download(ctx: Context, r: Release): File {
        val dest = File(ctx.cacheDir, "att/framy-update.apk").apply { parentFile?.mkdirs(); delete() }
        var url = URL(r.apk)
        repeat(5) { // GitHub redirects to its file host; follow https only
            val c = url.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 15_000; c.readTimeout = 60_000
            try {
                when (c.responseCode) {
                    200 -> { c.inputStream.use { i -> dest.outputStream().use { i.copyTo(it) } }; return dest }
                    301, 302, 303, 307, 308 -> url = URL(c.getHeaderField("Location")).also { if (it.protocol != "https") throw IOException("insecure redirect") }
                    else -> throw IOException("HTTP ${c.responseCode}")
                }
            } finally { c.disconnect() }
        }
        throw IOException("too many redirects")
    }

    /** Opens Android's installer. First time, Android asks the user to allow installs from Framy. */
    fun install(ctx: Context, apk: File) {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
