package app.framy.mail

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure rules for building a reply: subject, recipient, threading headers, quoted original. */
object ReplyLogic {
    private val QUOTE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)

    fun subject(original: String): String = if (Regex("(?i)^re:").containsMatchIn(original)) original else "Re: $original"

    fun recipient(replyTo: String?, from: String): String = replyTo?.takeIf { it.isNotBlank() } ?: from

    fun references(origReferences: String?, messageId: String?): String? =
        listOfNotNull(origReferences?.takeIf { it.isNotBlank() }, messageId?.takeIf { it.isNotBlank() }).joinToString(" ").ifEmpty { null }

    fun quote(fromName: String, date: Long, text: String, zone: ZoneId = ZoneId.systemDefault()): String {
        val whenSent = QUOTE_FMT.format(Instant.ofEpochMilli(date).atZone(zone)).replace("am", "AM").replace("pm", "PM")
        return "On $whenSent, $fromName wrote:\n" + text.lines().joinToString("\n") { if (it.isBlank()) ">" else "> $it" }
    }
}
