package app.framy.mail

/**
 * Makes email HTML safe to show in a script-less WebView and removes open-tracking pixels.
 * shortcut: regex, not an HTML parser; a sender who hides a tracker in a normal-sized image still gets through, same as in Gmail.
 */
object HtmlClean {
    // Every [^>] / quoted run is bounded so crafted HTML (thousands of unclosed "<img") stays linear, not quadratic.
    // A tag longer than the bound slips past the cleaner, but the CSP in fit() still blocks scripts, frames and forms.
    private const val T = "[^>]{0,2000}"
    private val PAIRED = listOf("script", "iframe", "object", "form", "frameset", "noscript")
    private val VOID = Regex("(?is)</?(?:embed|link|input|iframe|frame|frameset|script|object|form|base)\\b$T>")
    private val REFRESH = Regex("(?is)<meta\\b$T?http-equiv\\s*=\\s*[\"']?refresh$T>")
    private val EVENTS = Regex("(?i)\\son\\w+\\s*=\\s*(\"[^\"]{0,4000}\"|'[^']{0,4000}'|[^\\s>]+)")
    private val IMG = Regex("(?is)<img\\b$T>")
    private val HOST = Regex("(?i)^(?:https?:)?//([^/:?#'\"\\s>]+)")
    private val TRACKERS = listOf(
        "list-manage.com", "mailchimp.com", "sendgrid.net", "hubspotemail.net", "hubspotlinks.com", "hs-analytics.net",
        "mailgun.org", "mandrillapp.com", "exct.net", "sparkpostmail.com", "mcsv.net", "rs6.net", "pixel.wp.com",
        "mixpanel.com", "google-analytics.com", "klaviyo.com", "customer.io", "intercom-mail.com",
    )

    fun isTracker(host: String): Boolean = host.lowercase().let { h -> TRACKERS.any { h == it || h.endsWith(".$it") } }

    /** Repeats until nothing changes, so a tag hidden inside another (`<ifr<iframe>ame>`) can't reassemble. */
    fun clean(html: String): String {
        var s = html
        repeat(5) {
            val next = once(s)
            if (next == s) return s
            s = next
        }
        return s
    }

    private fun once(html: String): String = PAIRED.fold(html, ::dropPaired)
        .replace(VOID, "").replace(REFRESH, "").replace(EVENTS, "")
        .replace(IMG) { if (isPixel(it.value)) "" else it.value }

    /** Removes <tag ...>...</tag> blocks with one forward scan (a lazy regex would rescan to the end for each unclosed tag). */
    internal fun dropPaired(s: String, tag: String): String {
        val open = Regex("<$tag\\b", RegexOption.IGNORE_CASE)
        val out = StringBuilder()
        var i = 0
        while (true) {
            val m = open.find(s, i) ?: break
            val close = s.indexOf("</$tag", m.range.first, ignoreCase = true)
            if (close < 0) break // unclosed: VOID drops the bare tag
            out.append(s, i, m.range.first)
            i = s.indexOf('>', close).let { if (it < 0) s.length else it + 1 }
        }
        return out.append(s, i, s.length).toString()
    }

    private val VIEWPORT = Regex("(?is)<meta\\b$T?name\\s*=\\s*[\"']?viewport$T>")
    private val HEAD = Regex("(?i)<head\\b$T>")

    /**
     * Lays the email out at phone width, so mobile-ready emails use their phone layout, then shrinks
     * only what is still too wide (fixed 600px newsletters), like Gmail. The CSP lets only our own
     * script (this nonce) run: anything a sender slipped past [clean] stays blocked.
     */
    fun fit(cleaned: String, nonce: String): String {
        val top = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; img-src https: http: data: cid:; " +
            "style-src 'unsafe-inline' https: http:; font-src https: http: data:; script-src 'nonce-$nonce'; base-uri 'none'; form-action 'none'\">" +
            "<style>img{max-width:100%!important;height:auto!important}</style>" // Gmail's rule: a picture never runs off the screen
        val body = cleaned.replace(VIEWPORT, "")
        // after <head>, not before <!DOCTYPE>: anything before the doctype drops the page into quirks mode
        val at = HEAD.find(body)?.range?.last?.plus(1) ?: 0
        return body.substring(0, at) + top + body.substring(at) +
            "<script nonce=\"$nonce\">(function(){function f(){var b=document.body;if(!b)return;b.style.zoom=1;" +
            "var w=document.documentElement.scrollWidth,v=window.innerWidth;if(w>v+1)b.style.zoom=v/w}" +
            "f();addEventListener('load',f)})()</script>"
    }

    private val ATTRS = listOf("width", "height", "style", "src").associateWith { Regex("(?is)\\s$it\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))") } // runs on one tag, already bounded

    private fun attr(tag: String, name: String): String? = ATTRS.getValue(name).find(tag)?.groupValues?.drop(2)?.firstOrNull { it.isNotEmpty() }

    private fun tiny(v: String?): Boolean = v?.let { Regex("^\\s*(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() }?.let { it <= 2 } ?: false

    private fun isPixel(tag: String): Boolean {
        if (tiny(attr(tag, "width")) || tiny(attr(tag, "height"))) return true
        val style = attr(tag, "style")?.lowercase()?.replace(Regex("\\s"), "") ?: ""
        if ("display:none" in style || "visibility:hidden" in style || Regex("opacity:0(\\.0*)?(;|$)").containsMatchIn(style)) return true
        if (Regex("(?:^|;)(?:width|height):(\\d+)px").findAll(style).any { it.groupValues[1].toInt() <= 2 }) return true
        val host = attr(tag, "src")?.let { HOST.find(it.trim())?.groupValues?.get(1) } ?: return false
        return isTracker(host)
    }
}
