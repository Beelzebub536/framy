package app.framy.mail

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Company logos for mail senders, from DuckDuckGo's icon service. People keep their coloured initial. */
object Logos {
    private const val DAY = 86_400_000L
    private val SECOND_LEVEL = setOf("co", "com", "ac", "edu", "org", "net", "gov")
    private val FREE_MAIL = setOf(
        "gmail.com", "googlemail.com", "outlook.com", "hotmail.com", "live.com", "msn.com", "icloud.com", "me.com",
        "proton.me", "protonmail.com", "aol.com", "gmx.com", "gmx.net", "zoho.com", "yandex.com",
    )

    /** The sender's registrable domain, or null for free mail, universities, and addresses without a real domain. */
    fun domainFor(address: String): String? {
        val host = address.substringAfter('@', "").trim().lowercase()
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return null
        // shortcut: a short list of two-part suffixes (com.bd, co.uk…) instead of the full Public Suffix List.
        val take = if (labels.size >= 3 && labels[labels.size - 2] in SECOND_LEVEL && labels.last().length == 2) 3 else 2
        val domain = labels.takeLast(take).joinToString(".")
        if (domain in FREE_MAIL || domain.startsWith("yahoo.") || domain.endsWith(".edu") || ".edu." in domain || ".ac." in domain) return null
        return domain
    }

    private fun hit(dir: File, domain: String) = File(dir, "logos/$domain.png")
    private fun miss(dir: File, domain: String) = File(dir, "logos/$domain.miss")
    private fun fresh(f: File, days: Int) = f.exists() && System.currentTimeMillis() - f.lastModified() < days * DAY

    /** The cached logo if present and fresh. Never touches the network. */
    fun cached(dir: File, domain: String): File? = hit(dir, domain).takeIf { fresh(it, 30) }

    /** Blocking. Returns the logo file, or null (and remembers the miss for 7 days). */
    fun fetch(dir: File, domain: String): File? {
        cached(dir, domain)?.let { return it }
        if (fresh(miss(dir, domain), 7)) return null
        return try {
            val c = (URL("https://icons.duckduckgo.com/ip3/$domain.ico").openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 10_000; instanceFollowRedirects = false
            }
            val bytes = try { if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else null } finally { c.disconnect() }
            val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            hit(dir, domain).parentFile?.mkdirs()
            if (bmp == null || bmp.width < 16) { miss(dir, domain).writeText(""); null }
            else hit(dir, domain).also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        } catch (e: Exception) { null }
    }
}
