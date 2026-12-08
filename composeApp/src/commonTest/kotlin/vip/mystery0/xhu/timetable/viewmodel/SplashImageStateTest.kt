package vip.mystery0.xhu.timetable.viewmodel

import androidx.compose.ui.graphics.Color
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SplashImageStateTest {
    @Test
    fun usesTheExistingHashAndPreservesExtensionCase() {
        assertEquals(
            "e9cd059e186ccd529886d42316b9641e965395077450889447c88c8d6d3ccc52.JPG",
            splashCacheFileName(42, "https://example.com/欢迎.JPG") { false },
        )
    }

    @Test
    fun signedUrlsUseTheImageExtensionAndReuseExistingLegacyFiles() {
        val url = "https://example.com/splash/photo.png?token=a.b#preview"
        val preferred = splashCacheFileName(42, url) { false }
        val legacy = preferred.substringBefore('.') + ".b#preview"
        assertEquals("png", preferred.substringAfterLast('.'))
        assertEquals(legacy, splashCacheFileName(42, url) { it == legacy })
        assertEquals(preferred, splashCacheFileName(42, url) { true })
        assertNotEquals(preferred, splashCacheFileName(42, url + "2") { false })
    }

    @Test
    fun missingOrUnsafeExtensionsStayWithinTheCacheDirectory() {
        listOf("https://cdn.test/image", "https://cdn.test/img.?ref=/tmp/a", "https://cdn.test/img.bad%2Fext").forEach { url ->
            val name = splashCacheFileName(42, url) { false }
            assertTrue(Regex("[0-9a-f]{64}\\.img").matches(name))
        }
        val url = "https://cdn.test/p.png?redirect=outside/../unrelated"
        val queried = mutableListOf<String>()
        splashCacheFileName(42, url) { queried.add(it); false }
        assertFalse(queried.any { '/' in it || '\\' in it })
    }

    @Test
    fun routeUsesCurrentFileOrRecoversCacheForAnOldUrlOrMissingPath() {
        val path = Path(SystemTemporaryDirectory, "启动图 %20 + ${Uuid.random()}.png")
        val cached = PlatformFile(path)
        SystemFileSystem.sink(path).close()
        try {
            assertEquals(cached.path, resolveSplashFile(cached.path) { error("unexpected lookup") }?.path)
            // 在 Apple 测试目标上，该值是 FileKit 实际生成的、带百分号编码的旧路由 URL。
            assertEquals(cached.path, resolveSplashFile(cached.absolutePath()) { error("unexpected lookup") }?.path)
            val oldUrl = "file:///previous%20container/splash.png"
            assertEquals(cached.path, resolveSplashFile(oldUrl) { cached }?.path)
            val missing = PlatformFile(Path(SystemTemporaryDirectory, "${path.name}.missing"))
            assertEquals(cached.path, resolveSplashFile(missing.path) { cached }?.path)
            assertNull(resolveSplashFile(oldUrl) { missing })
            assertNull(resolveSplashFile("https://example.com${cached.path}") { missing })
        } finally {
            SystemFileSystem.delete(path)
        }
    }

    @Test
    fun keepsNestedLegacyFilesAndRemovesDirectoryBlockingANewDownload() {
        val dir = Path(SystemTemporaryDirectory, "splash-${Uuid.random()}")
        val url = "https://cdn.img/image"
        val preferred = splashCacheFileName(42, url) { false }
        val nestedDir = Path(dir, preferred)
        val legacy = Path(nestedDir, "image")
        SystemFileSystem.createDirectories(nestedDir)
        try {
            SystemFileSystem.sink(legacy).close()
            val root = PlatformFile(dir)
            val target = splashCacheFile(root, 42, url)
            assertEquals(PlatformFile(legacy).path, target.path)
            clearStaleSplashFiles(sequenceOf(PlatformFile(nestedDir), PlatformFile(legacy)), listOf(target))
            assertTrue(SystemFileSystem.exists(legacy))
            SystemFileSystem.delete(legacy)
            val nextTarget = splashCacheFile(root, 42, url)
            clearStaleSplashFiles(sequenceOf(PlatformFile(nestedDir)), listOf(nextTarget))
            assertFalse(SystemFileSystem.exists(nestedDir))
        } finally {
            SystemFileSystem.delete(legacy, mustExist = false)
            SystemFileSystem.delete(nestedDir, mustExist = false)
            SystemFileSystem.delete(dir)
        }
    }

    @Test
    fun publishesOnlyCompletedDownloadsAndCleansThePartFileOnFailure() = runBlocking {
        val dir = Path(SystemTemporaryDirectory, "启动图 # %20 + ${Uuid.random()}")
        SystemFileSystem.createDirectories(dir)
        val target = splashCacheFile(PlatformFile(dir), 42, "https://cdn.test/图.JPG")
        val partPath = Path(target.path + ".part")
        try {
            target.write(byteArrayOf(0))
            assertFailsWith<IllegalStateException> {
                publishSplashFile(target) { part ->
                    part.write(byteArrayOf(1))
                    error("interrupted download")
                }
            }
            assertContentEquals(byteArrayOf(0), target.readBytes())
            assertFalse(SystemFileSystem.exists(partPath))
            val downloaded = byteArrayOf(1, 2, 3)
            publishSplashFile(target) { part -> part.write(downloaded) }
            assertFalse(SystemFileSystem.exists(partPath))
            assertContentEquals(downloaded, target.readBytes())

            SystemFileSystem.delete(Path(target.path))
            SystemFileSystem.createDirectories(Path(target.path))
            assertFailsWith<IllegalStateException> { publishSplashFile(target) { it.write(downloaded) } }
            assertTrue(SystemFileSystem.list(Path(target.path)).isEmpty())
            assertFalse(SystemFileSystem.exists(partPath))
        } finally {
            SystemFileSystem.delete(partPath, mustExist = false)
            SystemFileSystem.delete(Path(target.path), mustExist = false)
            SystemFileSystem.delete(dir)
        }
    }

    @Test
    fun onlyNavigatesToMainWhenTimerReachesZero() {
        assertFalse(shouldNavigateToMainFromSplash(SPLASH_TIMER_UNINITIALIZED))
        assertFalse(shouldNavigateToMainFromSplash(3))
        assertFalse(shouldNavigateToMainFromSplash(1))
        assertTrue(shouldNavigateToMainFromSplash(0))
    }

    @Test
    fun parsesSplashBackgroundColorSafely() {
        assertNull(parseSplashBackgroundColor(""))
        assertNull(parseSplashBackgroundColor("   "))
        assertNull(parseSplashBackgroundColor("not-a-color"))
        assertEquals(Color(0x98, 0xA6, 0xDE, 0xFF), parseSplashBackgroundColor("#98A6DE"))
        assertEquals(Color(0x2C, 0x2C, 0x62, 0x80), parseSplashBackgroundColor("#802C2C62"))
    }

    @Test
    fun normalizesSplashLocationUrl() {
        assertNull(normalizeSplashLocationUrl(""))
        assertNull(normalizeSplashLocationUrl("   "))
        assertEquals("https://example.com", normalizeSplashLocationUrl(" https://example.com "))
    }
}
