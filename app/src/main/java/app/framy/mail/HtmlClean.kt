package app.framy.mail

/**
 * Makes email HTML safe to show in a script-less WebView and removes open-tracking pixels.
 * shortcut: regex, not an HTML parser; a sender who hides a tracker in a normal-sized image still gets through, same as in Gmail.
 */
object HtmlClean {
    private val PAIRED = listOf("script", "iframe", "object", "form").associateWith { Regex("(?is)<$it\\b[^>]*>.*?</$it\\s*>") }
    private val VOID = Regex("(?is)</?(?:embed|link|input|iframe|script|object|form)\\b[^>]*>")
    private val REFRESH = Regex("(?is)<meta\\b[^>]*http-equiv\\s*=\\s*[\"']?refresh[^>]*>")
    private val EVENTS = Regex("(?i)\\s+on\\w+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)")
    private val IMG = Regex("(?is)<img\\b[^>]*>")
    private val HOST = Regex("(?i)^(?:https?:)?//([^/:?#'\"\\s>]+)")
    private val TRACKERS = listOf(
        "list-manage.com", "mailchimp.com", "sendgrid.net", "hubspotemail.net", "hubspotlinks.com", "hs-analytics.net",
        "mailgun.org", "mandrillapp.com", "exct.net", "sparkpostmail.com", "mcsv.net", "rs6.net", "pixel.wp.com",
        "mixpanel.com", "google-analytics.com", "klaviyo.com", "customer.io", "intercom-mail.com",
    )

    fun isTracker(host: String): Boolean = host.lowercase().let { h -> TRACKERS.any { h == it || h.endsWith(".$it") } }

    fun clean(html: String): String {
        val lower = html.lowercase()
        // only pair-match tags that are actually closed somewhere: unclosed ones would make the lazy match rescan to the end each time
        val paired = PAIRED.entries.fold(html) { s, (tag, re) -> if ("</$tag" in lower) s.replace(re, "") else s }
        return paired.replace(VOID, "").replace(REFRESH, "").replace(EVENTS, "")
            .replace(IMG) { if (isPixel(it.value)) "" else it.value }
    }

    private val VIEWPORT = Regex("(?is)<meta\\b[^>]*name\\s*=\\s*[\"']?viewport[^>]*>")

    /**
     * Lays the email out at phone width, so mobile-ready emails use their phone layout, then shrinks
     * only what is still too wide (fixed 600px newsletters), like Gmail. The CSP lets only our own
     * script (this nonce) run: anything a sender slipped past [clean] stays blocked.
     */
    fun fit(cleaned: String, nonce: String): String =
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"script-src 'nonce-$nonce'\">" +
            "<style>img{max-width:100%!important;height:auto!important}</style>" + // Gmail's rule: a picture never runs off the screen
            cleaned.replace(VIEWPORT, "") +
            "<script nonce=\"$nonce\">(function(){function f(){var b=document.body;if(!b)return;b.style.zoom=1;" +
            "var w=document.documentElement.scrollWidth,v=window.innerWidth;if(w>v+1)b.style.zoom=v/w}" +
            "f();addEventListener('load',f)})()</script>"

    private val ATTRS = listOf("width", "height", "style", "src").associateWith { Regex("(?is)\\s$it\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))") }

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
