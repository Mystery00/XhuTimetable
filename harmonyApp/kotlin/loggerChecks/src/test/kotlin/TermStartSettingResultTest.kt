import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import vip.mystery0.xhu.timetable.nativeui.termStartSettingResult
import kotlin.test.Test
import kotlin.test.assertEquals

class TermStartSettingResultTest {
    @Test
    fun adjustedSelectionReportsTheSavedMondayAcrossMonthAndYearBoundaries() {
        val wednesday = termStartSettingResult(LocalDate(2026, 9, 2), LocalDate(2026, 8, 31))
        assertEquals("已自动调整为所在周周一：2026年08月31日", wednesday.jsonObject.getValue("message").jsonPrimitive.content)

        val sunday = termStartSettingResult(LocalDate(2027, 1, 3), LocalDate(2026, 12, 28))
        assertEquals("已自动调整为所在周周一：2026年12月28日", sunday.jsonObject.getValue("message").jsonPrimitive.content)
    }

    @Test
    fun selectingTheSavedDateNeedsNoMessage() {
        val monday = LocalDate(2026, 8, 31)
        assertEquals(JsonNull, termStartSettingResult(monday, monday))
    }
}
