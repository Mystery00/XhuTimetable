import kotlinx.serialization.json.Json
import vip.mystery0.xhu.timetable.model.CustomUi
import vip.mystery0.xhu.timetable.model.TodayCourseStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TodayAppearanceTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun legacyAppearanceKeepsItsValuesAndUsesTimelineWithWeekStrip() {
        val legacy = """{"todayBackgroundAlpha":0.61,"weekItemHeight":111.0,"weekTitleTemplate":"旧模板"}"""
        val restored = json.decodeFromString<CustomUi>(legacy)
        assertEquals(TodayCourseStyle.TIMELINE, restored.todayCourseStyle)
        assertTrue(restored.showTodayWeekStrip)
        assertEquals(0.61f, restored.todayBackgroundAlpha)
        assertEquals(111f, restored.weekItemHeight)
        assertEquals("旧模板", restored.weekTitleTemplate)
    }

    @Test
    fun styleAndStripRoundTripAsIndependentChoices() {
        for (style in TodayCourseStyle.entries) {
            for (showStrip in listOf(true, false)) {
                val appearance = CustomUi(todayCourseStyle = style, showTodayWeekStrip = showStrip)
                assertEquals(appearance, json.decodeFromString<CustomUi>(json.encodeToString(appearance)))
            }
        }
    }
}
