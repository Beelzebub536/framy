package app.framy

import org.junit.Assert.assertEquals
import org.junit.Test

class LinksTest {
    @Test fun shortLabels() {
        assertEquals("chess.com/…", Links.short("https://www.chess.com/play/online?ref=abc"))
        assertEquals("chess.com", Links.short("https://chess.com/"))
        assertEquals("northsouth.edu/…", Links.short("http://northsouth.edu/a"))
        assertEquals("x.com/…", Links.short("www.x.com/path"))
        assertEquals("a@b.com", Links.short("mailto:a@b.com"))
    }

    @Test fun shortenAllInText() =
        assertEquals("Play here: chess.com/… now", Links.shortenAll("Play here: https://www.chess.com/play?x=1 now"))

    @Test fun trailingPunctuationStaysOutsideTheLink() =
        assertEquals("See chess.com/….", Links.shortenAll("See https://chess.com/a."))
}
