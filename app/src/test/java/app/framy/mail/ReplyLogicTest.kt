package app.framy.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class ReplyLogicTest {
    @Test fun subjectAddsRe() = assertEquals("Re: Invitation", ReplyLogic.subject("Invitation"))

    @Test fun subjectDoesNotStack() {
        assertEquals("Re: Invitation", ReplyLogic.subject("Re: Invitation"))
        assertEquals("RE: Invitation", ReplyLogic.subject("RE: Invitation"))
        assertEquals("Re: Fwd: x", ReplyLogic.subject("Fwd: x"))
        assertEquals("Re: (no subject)", ReplyLogic.subject("(no subject)"))
    }

    @Test fun recipientPrefersReplyTo() {
        assertEquals("list@x.com", ReplyLogic.recipient("list@x.com", "a@x.com"))
        assertEquals("a@x.com", ReplyLogic.recipient(null, "a@x.com"))
        assertEquals("a@x.com", ReplyLogic.recipient(" ", "a@x.com"))
    }

    @Test fun referencesChain() {
        assertEquals("<a@x> <b@x>", ReplyLogic.references("<a@x>", "<b@x>"))
        assertEquals("<b@x>", ReplyLogic.references(null, "<b@x>"))
        assertNull(ReplyLogic.references(null, null))
    }

    @Test fun quotePrefixesEveryLine() {
        val q = ReplyLogic.quote("Dr. Cynthia McKinney", 1_794_750_480_000L, "Dear all,\n\nSee you", ZoneId.of("UTC"))
        assertEquals("On 15 Nov 2026, 1:48 PM, Dr. Cynthia McKinney wrote:\n> Dear all,\n>\n> See you", q)
    }
}
