package app.framy.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlCleanTest {
    @Test fun removesDangerousTags() {
        val out = HtmlClean.clean("<p>Hi</p><script>x()</script><IFRAME src=a></IFRAME><form><input></form><link rel=stylesheet href=x><meta http-equiv=\"refresh\" content=\"0;url=x\">")
        assertEquals("<p>Hi</p>", out.trim())
    }

    @Test fun removesEventAttributes() {
        val out = HtmlClean.clean("<a href='x' onclick='y()' ONMOUSEOVER=z>a</a>")
        assertFalse(out.contains("onclick", true)); assertFalse(out.contains("onmouseover", true)); assertTrue(out.contains("href='x'"))
    }

    @Test fun removesPixelsBySizeStyleAndHost() {
        val html = """<img src="https://a.com/1.gif" width="1" height="1"><IMG
        src='https://a.com/2.gif' style="width:1px;height:1px"><img src=https://a.com/3.gif style="display:none">
        <img src="https://open.sendgrid.net/x.gif"><img src="https://a.com/4.gif" width="1px"><img src="https://a.com/logo.png" width="120">"""
        val out = HtmlClean.clean(html)
        for (gone in listOf("1.gif", "2.gif", "3.gif", "4.gif", "sendgrid")) assertFalse(gone, out.contains(gone))
        assertTrue(out.contains("logo.png"))
    }

    @Test fun keepsStyleBlocksAndNormalContent() {
        val out = HtmlClean.clean("<style>.a{color:red}</style><table><tr><td>Hi</td></tr></table>")
        assertTrue(out.contains("<style>")); assertTrue(out.contains("<td>Hi</td>"))
    }

    @Test fun trackerHosts() {
        assertTrue(HtmlClean.isTracker("open.sendgrid.net")); assertTrue(HtmlClean.isTracker("mandrillapp.com"))
        assertFalse(HtmlClean.isTracker("chess.com"))
    }

    @Test fun removesUnclosedObject() = assertEquals("<p>x</p>", HtmlClean.clean("<p>x</p><object data='https://evil.example/page'>").trim())

    @Test(timeout = 2000) fun manyUnclosedTagsStayFast() {
        HtmlClean.clean("<form>x".repeat(20_000) + "<img src=a.png>".repeat(2_000))
    }

    @Test fun fitUsesPhoneWidthAndOnlyOurScript() {
        val out = HtmlClean.fit("<meta name='viewport' content='width=600'><p>x</p>", "abc")
        assertFalse(out.contains("width=600"))
        assertTrue(out.contains("width=device-width"))
        assertTrue(out.contains("script-src 'nonce-abc'"))
        assertTrue(out.contains("<script nonce=\"abc\">"))
    }

    @Test fun nestedTagsCannotReassemble() {
        val out = HtmlClean.clean("<ifr<iframe>ame src=https://evil.example></iframe><fo<form>rm action=x>")
        assertFalse(out.contains("iframe", ignoreCase = true)); assertFalse(out.contains("<form", ignoreCase = true))
    }

    @Test fun framesetRemoved() = assertFalse(HtmlClean.clean("<frameset><frame src=https://evil.example></frameset>").contains("frame"))

    @Test fun cspBlocksEverythingButImagesStylesAndOurScript() {
        val out = HtmlClean.fit("<p>x</p>", "n")
        assertTrue(out.contains("default-src 'none'")); assertTrue(out.contains("form-action 'none'"))
    }

    @Test fun fitGoesAfterHeadNotBeforeDoctype() {
        val out = HtmlClean.fit("<!DOCTYPE html><html><head><title>t</title></head><body>x</body></html>", "n")
        assertTrue(out.startsWith("<!DOCTYPE html><html><head><meta name=\"viewport\""))
    }

        @Test(timeout = 10_000) fun craftedUnclosedTagsStayFast() {
        // sized for slow CI runners: bounded takes well under a second here, unbounded took minutes
        HtmlClean.clean("<img".repeat(40_000) + " onx=\"".repeat(40_000) + " ".repeat(100_000) + "</script>" + "<script>".repeat(20_000))
        app.framy.canvas.CanvasLogic.stripHtml("<".repeat(100_000) + "<style>".repeat(20_000))
    }
}
