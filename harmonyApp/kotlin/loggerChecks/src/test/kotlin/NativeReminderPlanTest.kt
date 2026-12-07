import kotlinx.datetime.*
import vip.mystery0.xhu.timetable.nativeui.*
import kotlin.test.*

class NativeReminderPlanTest {
    private val today = LocalDate(2026, 12, 31)
    private val nextDay = LocalDate(2027, 1, 1)
    private val time = LocalTime(20, 15)
    private val exam = ReminderExam(nextDay, "数学", "09:00 - 11:00", "一教")
    private fun course(slot: Int, account: String = "a") = ReminderCourse(
        account, "相同课程", "物理", listOf(1), nextDay.dayOfWeek, slot, slot,
        "${slot + 7}:00", "${slot + 8}:00", "实验楼",
    )

    @Test fun mergesAdjacentSlotsWithinOneAccountAndKeepsBothReminderTypes() {
        val plan = reminderPlan(today.atTime(20, 14), time, today,
            listOf(course(1), course(2), course(1, "b")), listOf(exam))
        assertEquals(listOf("course", "exam"), plan.map { it.type })
        assertEquals(listOf(2026, 12, 31, 20, 15), plan.first().run { listOf(year, month, day, hour, minute) })
        assertTrue(plan.first().title.contains("2节"))
        assertTrue(plan.first().content.contains("8:00 - 10:00"))
        assertTrue(plan.last().content.contains("数学"))
    }

    @Test fun skipsElapsedMinutesAndLimitsTheWindowToSevenFutureFirings() {
        val exams = (0..9).map { exam.copy(date = nextDay.plus(it, DateTimeUnit.DAY)) }
        val plan = reminderPlan(today.atTime(time), time, today, emptyList(), exams)
        assertEquals((1..7).toList(), plan.map { it.day })
        assertTrue(plan.all { it.year == 2027 && it.month == 1 })
    }

    @Test fun disabledRemindersHaveNoTriggerEvenWhenATimeIsSaved() {
        assertNull(activeReminderTime(time, notifyCourse = false, notifyExam = false))
        assertNull(activeReminderTime(null, notifyCourse = true, notifyExam = true))
        assertEquals(time, activeReminderTime(time, notifyCourse = false, notifyExam = true))
    }

    @Test fun capsBothDailySummariesAtFourteenEvenWhenMoreDaysHaveData() {
        val dates = (0..9).map { nextDay.plus(it, DateTimeUnit.DAY) }
        val courses = DayOfWeek.entries.map { course(1).copy(day = it, weeks = listOf(1, 2, 3)) }
        val plan = reminderPlan(today.atTime(12, 0), time, today, courses, dates.map { exam.copy(date = it) })
        assertEquals(14, plan.size)
        assertEquals(7, plan.map { LocalDate(it.year, it.month, it.day) }.distinct().size)
        assertEquals(7, plan.count { it.type == "course" })
        assertEquals(7, plan.count { it.type == "exam" })
    }

    @Test fun ignoresUnscheduledDaysAndWeeks() {
        val plan = reminderPlan(today.atTime(19, 0), time, nextDay.plus(1, DateTimeUnit.DAY),
            listOf(course(1)), emptyList())
        assertTrue(plan.isEmpty())
    }
}
