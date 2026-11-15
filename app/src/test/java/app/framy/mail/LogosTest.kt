package app.framy.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogosTest {
    @Test fun companyDomains() {
        assertEquals("chess.com", Logos.domainFor("hello@chess.com"))
        assertEquals("chess.com", Logos.domainFor("x@mail.CHESS.com"))
        assertEquals("daraz.com.bd", Logos.domainFor("a@info.daraz.com.bd"))
        assertEquals("bbc.co.uk", Logos.domainFor("a@news.bbc.co.uk"))
    }

    @Test fun peopleKeepInitials() {
        for (a in listOf("a@gmail.com", "a@googlemail.com", "a@yahoo.co.uk", "a@outlook.com", "a@hotmail.com", "a@icloud.com",
            "a@proton.me", "director.oea@northsouth.edu", "a@cs.ox.ac.uk", "a@du.edu.bd", "", "nobody", "a@localhost"))
            assertNull(a, Logos.domainFor(a))
    }
}
