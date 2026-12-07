import kotlinx.datetime.LocalDate
import vip.mystery0.xhu.timetable.viewmodel.SplashPolicy
import kotlin.test.*

class SplashPolicyTest {
    @Test fun firstManifestSchedulesDownloadsEvenWithoutDirectory() {
        assertTrue(SplashPolicy.shouldRefresh(true, false))
        assertTrue(SplashPolicy.shouldRefresh(false, true))
        assertFalse(SplashPolicy.shouldRefresh(false, false))
    }

    @Test fun onlyPositiveDurationWithinInclusiveWindowCanBeShown() {
        assertTrue(SplashPolicy.visible(10, 20, 3, 10))
        assertTrue(SplashPolicy.visible(10, 20, 3, 20))
        assertFalse(SplashPolicy.visible(10, 20, 3, 21))
        assertFalse(SplashPolicy.visible(10, 20, 3, 9))
        assertFalse(SplashPolicy.visible(10, 20, 0, 15))
    }

    @Test fun sevenCalendarDaysCrossYearBoundary() {
        val until = SplashPolicy.hideUntil(LocalDate(2026, 12, 28))
        assertEquals(LocalDate(2027, 1, 4), until)
        assertTrue(SplashPolicy.hidden(LocalDate(2027, 1, 3), until))
        assertFalse(SplashPolicy.hidden(until, until))
    }

    @Test fun urlCannotInjectCachePath() {
        assertEquals("png", SplashPolicy.extension("https://example.org/test.png?v=2#pic"))
        assertEquals("img", SplashPolicy.extension("https://example.org/path/no-extension"))
        assertEquals("img", SplashPolicy.extension("https://example.org/a.jpg/../"))
    }
}
