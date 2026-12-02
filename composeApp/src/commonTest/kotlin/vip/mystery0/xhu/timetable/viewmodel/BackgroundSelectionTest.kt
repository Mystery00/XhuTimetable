package vip.mystery0.xhu.timetable.viewmodel

import kotlin.test.Test
import kotlin.test.assertEquals

class BackgroundSelectionTest {
    private val bg1 = Background(
        backgroundId = 101L,
        resourceId = 201L,
        thumbnailUrl = "https://example.com/thumb1.jpg",
        imageUrl = "https://example.com/bg1.jpg?token=abc",
    )
    private val bg2 = Background(
        backgroundId = 102L,
        resourceId = 202L,
        thumbnailUrl = "https://example.com/thumb2.png",
        imageUrl = "https://example.com/bg2.png",
    )
    private val defaultBg = Background(0L, 0L, imageResUri = "default")

    @Test
    fun resolvesBuiltInWallpaperByHashKeyInsteadOfStayingOnDefault() {
        val list = listOf(defaultBg, bg1, bg2)
        assertEquals(0L, resolveSelectedBackgroundId(list, isCustomImage = false, fileNameWithoutExtension = null))
        assertEquals(101L, resolveSelectedBackgroundId(list, isCustomImage = false, fileNameWithoutExtension = bg1.getHashKey()))
        assertEquals(102L, resolveSelectedBackgroundId(list, isCustomImage = false, fileNameWithoutExtension = bg2.getHashKey()))
        assertEquals(-1L, resolveSelectedBackgroundId(list, isCustomImage = true, fileNameWithoutExtension = "background-123"))
        assertEquals(0L, resolveSelectedBackgroundId(list, isCustomImage = false, fileNameWithoutExtension = "unknown-hash"))
    }

    @Test
    fun stateTransitionsPreserveSelectedBackgroundId() {
        val state = BackgroundListState(
            loading = false,
            backgroundList = listOf(defaultBg, bg1),
            selectedBackgroundId = 101L,
        )
        assertEquals(101L, state.loadWithList(true).selectedBackgroundId)
        assertEquals(101L, state.replaceMessage("网络失败").selectedBackgroundId)
    }

    @Test
    fun sanitizesUrlExtensionWithQueryParameters() {
        assertEquals("jpg", sanitizeBackgroundExtension("https://example.com/bg1.jpg?token=abc"))
        assertEquals("png", sanitizeBackgroundExtension("https://example.com/bg2.PNG#frag"))
        assertEquals("jpg", sanitizeBackgroundExtension("https://example.com/noext"))
    }
}
