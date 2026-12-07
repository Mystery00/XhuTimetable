import vip.mystery0.xhu.timetable.nativeui.SchoolCalendarCacheKey
import java.security.MessageDigest
import kotlin.test.*

class SchoolCalendarCacheTest {
    private fun key(url: String) = SchoolCalendarCacheKey.from(url) { value ->
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    @Test fun fullUrlDeterminesDirectoryAndOnlyImageExtensionEntersFilename() {
        val url = "https://cdn.example.edu/images/北区.PNG?signature=one#page"
        val first = key(url)
        assertTrue(first.directory.matches(Regex("[a-f0-9]{64}")))
        assertEquals("校历.png", first.filename)
        assertEquals(first, key(url))
        assertEquals("校历.jpg", key("https://cdn.example.edu/old.png#page").legacyFilename)
        assertEquals("校历.jpg", key("https://cdn.example.edu?next=/a.png").filename)
        assertNotEquals(first.directory, key(url.replace("one", "two")).directory)
        assertEquals("校历.jpg", key("https://cdn.example.edu/file?name=../../private.db").filename)
    }

    @Test fun rejectsPathsAndAmbiguousUrlsBeforeLookingUpFiles() {
        for (input in listOf("", "/private/files", "../store", "file:///tmp/a.jpg", "content://photos/1",
            "https:///missing-host", "https://user:pass@example.edu/a", "https://example.edu/../a",
            "https://example.edu/%2e%2e/other", "https://example.edu/a%2f..%2fprivate", "https://example.edu/a\\b", "https://example.edu/x\u0000.png")) {
            assertFailsWith<IllegalArgumentException>(input) { key(input) }
        }
        assertFailsWith<IllegalArgumentException> { SchoolCalendarCacheKey.from("https://example.edu/image") { "../private" } }
    }
}
