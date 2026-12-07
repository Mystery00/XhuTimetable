package vip.mystery0.xhu.timetable.viewmodel

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SplashImageStateTest {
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
