package app.framy.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

class BodyCacheTest {
    @Test fun savedBodyReadsBackTheSame() {
        MailService.bodies = Files.createTempDirectory("bodies").toFile()
        val b = MailBody("<p>hi</p>", null, listOf("a.pdf" to 12L), "<id@x>", null, "reply@x")
        MailService.save(7, b)
        assertEquals(b, MailService.cached(7))
        assertNull(MailService.cached(8))
    }
}
