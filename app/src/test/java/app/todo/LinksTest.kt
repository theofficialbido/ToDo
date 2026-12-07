package app.todo

import app.todo.data.findLinks
import app.todo.data.linkUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class LinksTest {
    @Test
    fun findsUrlsAndBareDomains() {
        assertEquals(
            listOf("https://example.org/guide/start/", "example.com/book.php", "www.example.net"),
            findLinks(
                "Visit https://example.org/guide/start/. Read example.com/book.php, then get www.example.net.",
            ),
        )
    }

    @Test
    fun ignoresPlainTextEmailsAndFileNames() {
        assertEquals(emptyList<String>(), findLinks("Exercises 4-8, e.g. notes.md and scan.py; mail me@example.com"))
    }

    @Test
    fun barePlanLinksOpenOverHttps() {
        assertEquals("https://example.com", linkUrl("example.com"))
        assertEquals("http://x.org", linkUrl("http://x.org"))
    }
}
