package app.framy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun newerComparesNumbers() {
        assertTrue(Updates.newer("0.4.0", "0.3.9"))
        assertTrue(Updates.newer("0.3.10", "0.3.9"))
        assertTrue(Updates.newer("0.4.0", "0.1.0-dev"))
        assertFalse(Updates.newer("0.3.0", "0.3.0"))
        assertFalse(Updates.newer("0.2.9", "0.3.0"))
    }

    @Test fun parseAcceptsOnlyFramyReleases() {
        val ok = """{"version":"0.4.0","apk":"https://github.com/Beelzebub536/framy/releases/download/v0.4.0/framy-v0.4.0.apk","notes":"n"}"""
        assertEquals("0.4.0", Updates.parse(ok)?.version)
        assertNull(Updates.parse("""{"version":"9.9.9","apk":"https://evil.example/framy.apk"}"""))
        assertNull(Updates.parse("not json"))
    }
}
