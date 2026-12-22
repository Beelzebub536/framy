package app.framy.mail

import android.content.Context
import app.framy.MailItem
import app.framy.Notify
import app.framy.Secrets
import app.framy.Store
import com.sun.mail.imap.IMAPFolder
import java.io.File
import java.util.Properties
import org.json.JSONArray
import org.json.JSONObject
import javax.mail.AuthenticationFailedException
import javax.mail.FetchProfile
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Part
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeUtility

data class MailBody(
    val html: String?, val plain: String?, val attachments: List<Pair<String, Long>>,
    val messageId: String?, val references: String?, val replyTo: String?,
)

/** Checks Gmail's INBOX read-only on each tick (~6-10 min): no open connection, no ongoing notification. */
object MailService {
    private const val HOST = "imap.gmail.com"
    private const val FIRST_RUN_LIST = 20
    private const val CACHED_BODIES = 100
    /** Bodies saved when mail arrives, so opening an email needs no Gmail login. Set in FramyApp. */
    lateinit var bodies: File

    /** One-off login check for Settings. True if Gmail accepts this address + app password. */
    fun testLogin(address: String, password: String): Boolean = try {
        session().getStore("imaps").apply { connect(HOST, 993, address, password) }.close(); true
    } catch (e: Exception) { false }

    private const val SMTP_HOST = "smtp.gmail.com"

    private fun smtpSession() = Session.getInstance(Properties().apply {
        put("mail.smtps.connectiontimeout", "20000")
        put("mail.smtps.timeout", "30000")
        put("mail.smtps.ssl.checkserveridentity", "true")
        put("mail.smtps.auth", "true")
    })

    /** Login check for sending. Sends nothing. */
    fun testSend(address: String, password: String): Boolean = try {
        smtpSession().getTransport("smtps").apply { connect(SMTP_HOST, 465, address, password) }.close(); true
    } catch (e: Exception) { false }

    /** Sends one plain-text reply. Never touches the IMAP state: a refused send must not stop instant mail. */
    fun sendReply(to: String, subject: String, body: String, inReplyTo: String?, references: String?) {
        val address = Secrets.get("mailAddress") ?: throw javax.mail.AuthenticationFailedException("no address")
        val password = Secrets.get("mailPassword") ?: throw javax.mail.AuthenticationFailedException("no password")
        val session = smtpSession()
        val msg = MimeMessage(session).apply {
            setFrom(InternetAddress(address))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
            setSubject(subject, "UTF-8")
            setText(body, "UTF-8")
            inReplyTo?.let { setHeader("In-Reply-To", it) }
            references?.let { setHeader("References", it) }
        }
        session.getTransport("smtps").use { t -> t.connect(SMTP_HOST, 465, address, password); msg.saveChanges(); t.sendMessage(msg, msg.allRecipients) }
    }


    fun configured() = Secrets.has("mailAddress") && Secrets.has("mailPassword")

    /** Blocking; one short connection. New mail goes to the list and notifies. Wrong password stops polling until fixed. */
    @Synchronized fun poll(ctx: Context) {
        if (!configured() || Store.mail.value.authRejected) return
        try {
            withInbox { sync(ctx, it) }
            if (!Store.mail.value.live) Store.updateMail { it.copy(live = true) }
        } catch (e: AuthenticationFailedException) {
            Store.updateMail { it.copy(live = false, authRejected = true) }
            Notify.problem(ctx, Notify.PROBLEM_MAIL, "Gmail rejected the app password. Update it in Settings.")
        }
    }

    private fun sync(ctx: Context, f: IMAPFolder) {
        val count = f.messageCount
        val maxUid = if (count > 0) f.getUID(f.getMessage(count)) else 0L
        val st = Store.mail.value
        val step = MailLogic.cursor(st.uidValidity, st.lastUid, f.uidValidity, maxUid)
        step.resetTo?.let { to ->
            // First run (or mailbox reset): show the latest few in the list, notify nothing.
            val recent = if (count > 0) fetch(f, f.getMessages(maxOf(1, count - FIRST_RUN_LIST + 1), count)) else emptyList()
            Store.updateMail { it.copy(uidValidity = f.uidValidity, lastUid = to, items = recent.map { m -> m.copy(read = true) }) }
        }
        step.fetchFromUid?.let { from ->
            val fresh = fetch(f, f.getMessagesByUID(from, UIDFolder.LASTUID)).filter { it.uid >= from }
            if (fresh.isNotEmpty()) {
                Store.updateMail { s -> s.copy(lastUid = maxOf(s.lastUid, fresh.maxOf { it.uid }), items = fresh + s.items.filter { o -> fresh.none { it.uid == o.uid } }) }
                Notify.mail(ctx, MailLogic.visible(fresh, Store.mail.value.hidden))
            }
        }
        val keep = Store.mail.value.items.take(CACHED_BODIES).map { "${it.uid}.json" }.toSet()
        bodies.listFiles()?.forEach { if (it.name !in keep) it.delete() }
    }

    private fun session() = Session.getInstance(Properties().apply {
        put("mail.imaps.connectiontimeout", "20000")
        put("mail.imaps.timeout", "30000")
        put("mail.imaps.ssl.checkserveridentity", "true")
    })

    private fun <T> withInbox(block: (IMAPFolder) -> T): T {
        val s = session().getStore("imaps")
        s.connect(HOST, 993, Secrets.get("mailAddress"), Secrets.get("mailPassword"))
        try {
            val f = s.getFolder("INBOX") as IMAPFolder
            f.open(Folder.READ_ONLY) // EXAMINE: nothing is ever marked read, moved or deleted
            try { return block(f) } finally { f.close(false) }
        } finally { s.close() }
    }

    /** Body parts, attachments (name, size) and reply headers of one message. From the cache when saved, else one short connection. */
    fun fetchBody(uid: Long): MailBody = cached(uid) ?: withInbox { f ->
        val m = f.getMessageByUID(uid) ?: return@withInbox MailBody(null, null, emptyList(), null, null, null)
        bodyOf(m).also { save(uid, it) }
    }

    private fun bodyOf(m: Message): MailBody {
        val (plain, html) = textParts(m)
        val from = (m.from?.firstOrNull() as? InternetAddress)?.address
        val replyTo = (m.replyTo?.firstOrNull() as? InternetAddress)?.address?.takeIf { !it.equals(from, ignoreCase = true) }
        return MailBody(html, plain, attachments(m).map { (name, p) -> name to p.size.toLong() },
            (m as MimeMessage).messageID, m.getHeader("References")?.firstOrNull(), replyTo)
    }

    internal fun save(uid: Long, b: MailBody) = try {
        val o = JSONObject().put("html", b.html).put("plain", b.plain).put("messageId", b.messageId).put("references", b.references).put("replyTo", b.replyTo)
            .put("attachments", JSONArray(b.attachments.map { JSONObject().put("name", it.first).put("size", it.second) }))
        bodies.mkdirs()
        val tmp = File(bodies, "$uid.tmp"); tmp.writeText(o.toString()); tmp.renameTo(File(bodies, "$uid.json"))
    } catch (e: Exception) { false } // a cache miss only costs a download

    internal fun cached(uid: Long): MailBody? = try {
        File(bodies, "$uid.json").takeIf { it.exists() }?.readText()?.let { JSONObject(it) }?.let { o ->
            fun str(k: String) = if (o.isNull(k)) null else o.getString(k)
            val a = o.getJSONArray("attachments")
            MailBody(str("html"), str("plain"), (0 until a.length()).map { a.getJSONObject(it).let { x -> x.getString("name") to x.getLong("size") } },
                str("messageId"), str("references"), str("replyTo"))
        }
    } catch (e: Exception) { null }

    fun saveAttachment(uid: Long, name: String, dest: File) = withInbox { f ->
        val p = f.getMessageByUID(uid)?.let { attachments(it).firstOrNull { (n, _) -> n == name }?.second }
            ?: error("attachment not found")
        dest.parentFile?.mkdirs()
        p.inputStream.use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
    }

    private fun textParts(p: Part): Pair<String?, String?> {
        if (Part.ATTACHMENT.equals(p.disposition, true)) return null to null
        return when {
            p.isMimeType("text/plain") -> (p.content as? String) to null
            p.isMimeType("text/html") -> null to (p.content as? String)
            p.isMimeType("multipart/*") -> {
                val mp = p.content as javax.mail.Multipart
                var plain: String? = null; var html: String? = null
                for (i in 0 until mp.count) {
                    val (a, b) = textParts(mp.getBodyPart(i))
                    plain = plain ?: a; html = html ?: b
                }
                plain to html
            }
            else -> null to null
        }
    }

    private fun attachments(p: Part): List<Pair<String, Part>> = when {
        p.isMimeType("multipart/*") -> (p.content as javax.mail.Multipart).let { mp -> (0 until mp.count).flatMap { attachments(mp.getBodyPart(it)) } }
        Part.ATTACHMENT.equals(p.disposition, true) && p.fileName != null -> listOf(MimeUtility.decodeText(p.fileName) to p)
        else -> emptyList()
    }

    private fun toItem(f: IMAPFolder, m: Message): MailItem {
        val from = m.from?.firstOrNull() as? InternetAddress
        val addr = from?.address ?: ""
        val uid = f.getUID(m)
        // the body is downloaded here anyway (for the snippet): keep it so opening the email is instant
        val body = try { bodyOf(m).also { save(uid, it) } } catch (e: Exception) { null }
        return MailItem(
            uid = uid, fromName = MailLogic.sender(from?.personal, addr), fromAddr = addr,
            subject = m.subject?.takeIf { it.isNotBlank() } ?: "(no subject)",
            date = (m.receivedDate ?: m.sentDate)?.time ?: System.currentTimeMillis(),
            snippet = MailLogic.snippet(body?.plain, body?.html),
        )
    }

    private fun fetch(f: IMAPFolder, msgs: Array<Message>): List<MailItem> {
        f.fetch(msgs, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE); add(FetchProfile.Item.CONTENT_INFO); add(UIDFolder.FetchProfileItem.UID); add("References") })
        return msgs.map { toItem(f, it) }
    }
}
