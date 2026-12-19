package app.seatcue.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AboutRulesTest {
    @Test fun joinsHardWrappedLines() {
        assertEquals("one two three four", reflowLicence("one two\nthree\nfour"))
    }

    @Test fun keepsParagraphBreaks() {
        assertEquals("first line\n\nsecond line", reflowLicence("first\nline\n\nsecond\nline"))
    }

    @Test fun keepsCopyrightIndentedAndListLinesApart() {
        val src = "ISC License\n\nCopyright (c) 1\nCopyright (c) 2\n\nterms:\n  indented\n- item\nmore words\nwrapped"
        assertEquals("ISC License\n\nCopyright (c) 1\nCopyright (c) 2\n\nterms:\n  indented\n- item more words wrapped", reflowLicence(src))
    }

    @Test fun isIdempotent() {
        val src = "ISC License\n\nCopyright (c) 1\nCopyright (c) 2\n\nPermission to use,\ncopy, modify\n\n  indented\n1. item\nmore"
        val once = reflowLicence(src)
        assertEquals(once, reflowLicence(once))
    }

    @Test fun neverChangesWording() {
        val src = "THE SOFTWARE IS PROVIDED \"AS IS\" AND THE AUTHOR DISCLAIMS ALL WARRANTIES\nWITH REGARD TO THIS SOFTWARE"
        assertEquals(src.split(Regex("\\s+")), reflowLicence(src).split(Regex("\\s+")))
    }
}
