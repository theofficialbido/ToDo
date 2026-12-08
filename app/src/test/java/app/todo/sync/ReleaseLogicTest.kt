package app.todo.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseLogicTest {
    @Test fun comparesNumericallyPerPart() {
        assertTrue(ReleaseLogic.isNewer("1.23", "1.22"))
        assertTrue(ReleaseLogic.isNewer("1.10", "1.9"))
        assertFalse(ReleaseLogic.isNewer("1.9", "1.10"))
        assertFalse(ReleaseLogic.isNewer("1.5", "1.5"))
        assertEquals(0, ReleaseLogic.compareVersions("1.0.0", "1.0"))
        assertTrue(ReleaseLogic.isNewer("1.0.1", "1.0"))
    }

    @Test fun stripsPrefixAndSuffix() {
        assertEquals("1.22", ReleaseLogic.cleanVersion("v1.22"))
        assertEquals("1.5", ReleaseLogic.cleanVersion("1.5-debug"))
        assertFalse(ReleaseLogic.isNewer("v1.5", "1.5-debug"))
    }

    private val json = """
        {"tag_name":"v1.6","name":"ToDo 1.6","body":"- Faster\n- Fixes","html_url":"https://github.com/o/r/releases/tag/v1.6",
         "draft":false,"prerelease":false,
         "assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":3},
                   {"name":"ToDo-1.6.apk","browser_download_url":"https://github.com/o/r/releases/download/v1.6/ToDo-1.6.apk","size":4096}]}
    """.trimIndent()

    @Test fun parsesRelease() {
        val r = ReleaseLogic.parse(json)!!
        assertEquals("1.6", r.version)
        assertEquals("ToDo 1.6", r.name)
        assertEquals("- Faster\n- Fixes", r.notes)
        assertEquals("https://github.com/o/r/releases/tag/v1.6", r.htmlUrl)
        assertEquals("https://github.com/o/r/releases/download/v1.6/ToDo-1.6.apk", r.apkUrl)
        assertEquals(4096L, r.apkSize)
    }

    @Test fun skipsDraftsPrereleasesAndReleasesWithoutApk() {
        assertNull(ReleaseLogic.parse(json.replace("\"draft\":false", "\"draft\":true")))
        assertNull(ReleaseLogic.parse(json.replace("\"prerelease\":false", "\"prerelease\":true")))
        assertNull(ReleaseLogic.parse("""{"tag_name":"v2","assets":[{"name":"a.zip","browser_download_url":"u","size":1}]}"""))
        assertNotNull(ReleaseLogic.parse(json))
    }
}
