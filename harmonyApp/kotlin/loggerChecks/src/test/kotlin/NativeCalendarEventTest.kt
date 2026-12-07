import kotlinx.serialization.json.*
import vip.mystery0.xhu.timetable.nativeui.calendarEventPayload
import kotlin.test.*
import kotlin.time.Instant

class NativeCalendarEventTest {
    private val start = Instant.parse("2026-09-06T16:00:00Z")
    private val end = Instant.parse("2026-09-07T16:00:00Z")

    @Test fun allDayKeepsBothBeijingMidnights() {
        val event = calendarEventPayload("全天事项", start, end, "", "", true, emptyList())
        assertEquals(start.toEpochMilliseconds(), event.getValue("startTime").jsonPrimitive.long)
        assertEquals(end.toEpochMilliseconds(), event.getValue("endTime").jsonPrimitive.long)
        assertTrue(event.getValue("isAllDay").jsonPrimitive.boolean)
        assertEquals("", event.getValue("description").jsonPrimitive.content)
    }

    @Test fun courseKeepsLocationAndPeopleInNotes() {
        val event = calendarEventPayload("数学", start, end, "一教", "带教材", false, listOf("张老师", "李老师"))
        assertEquals("数学", event.getValue("title").jsonPrimitive.content)
        assertEquals("一教", event.getValue("location").jsonPrimitive.content)
        assertFalse(event.getValue("isAllDay").jsonPrimitive.boolean)
        assertEquals("带教材\n相关人员：张老师、李老师", event.getValue("description").jsonPrimitive.content)
    }

    @Test fun invalidRangeFailsBeforeWritingCalendars() {
        assertFailsWith<IllegalArgumentException> { calendarEventPayload("事项", end, start, "", "", true, emptyList()) }
    }
}
