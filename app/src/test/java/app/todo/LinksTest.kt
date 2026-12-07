package com.bido.todo

import com.bido.todo.data.findLinks
import com.bido.todo.data.linkUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class LinksTest {
    @Test
    fun findsUrlsAndBareDomains() {
        assertEquals(
            listOf("https://overthewire.org/wargames/bandit/", "linuxcommand.org/tlcl.php", "www.wireshark.org"),
            findLinks(
                "Play https://overthewire.org/wargames/bandit/. Read linuxcommand.org/tlcl.php, then get www.wireshark.org.",
            ),
        )
    }

    @Test
    fun ignoresPlainTextEmailsAndFileNames() {
        assertEquals(emptyList<String>(), findLinks("Bandit levels 4-8, e.g. notes.md and scan.py; mail me@example.com"))
    }

    @Test
    fun barePlanLinksOpenOverHttps() {
        assertEquals("https://professormesser.com", linkUrl("professormesser.com"))
        assertEquals("http://x.org", linkUrl("http://x.org"))
    }
}
