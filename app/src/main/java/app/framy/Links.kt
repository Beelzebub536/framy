package app.framy

/** Turns long links into short labels like "chess.com/…". The full link stays behind the label. */
object Links {
    /** http(s) or www links; never ends on trailing punctuation. */
    val URL = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>\"']*[^\\s<>\"'.,;:!?)\\]]")

    fun short(url: String): String {
        if (url.startsWith("mailto:", ignoreCase = true)) return url.substring(7).substringBefore('?')
        val noScheme = url.replace(Regex("(?i)^[a-z][a-z0-9+.-]*://"), "").replace(Regex("(?i)^www\\."), "")
        val host = noScheme.takeWhile { it !in "/?#" }
        val rest = noScheme.substring(host.length)
        return if (rest.isEmpty() || rest == "/") host.lowercase() else "${host.lowercase()}/…"
    }

    fun shortenAll(text: String): String = text.replace(URL) { short(it.value) }
}
