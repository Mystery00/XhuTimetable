package vip.mystery0.xhu.timetable.model

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import vip.mystery0.xhu.timetable.model.request.AUDIT_COURSE_EXTRA_TAG
import vip.mystery0.xhu.timetable.model.request.CustomCourseRequest
import vip.mystery0.xhu.timetable.model.request.customCourseTagLabel
import vip.mystery0.xhu.timetable.model.request.hasAuditCourseTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CourseTagAndSortTest {
    @Test
    fun withAuditCourseTagAddsTagOnce() {
        val base = CustomCourseRequest.buildOf(
            courseName = "大学生心理健康",
            weekList = listOf(6, 7, 8, 9, 10, 11, 12, 13),
            day = DayOfWeek.WEDNESDAY,
            startDayTime = 5,
            endDayTime = 6,
            location = "4A-206多媒体160座",
            teacher = "李鑫蕾",
        )
        val tagged = base.withAuditCourseTag()
        assertEquals(listOf(AUDIT_COURSE_EXTRA_TAG), tagged.extraData)
        assertTrue(tagged.extraData.orEmpty().hasAuditCourseTag())

        // 重复调用不重复追加
        val taggedTwice = tagged.withAuditCourseTag()
        assertEquals(listOf(AUDIT_COURSE_EXTRA_TAG), taggedTwice.extraData)
    }

    @Test
    fun customCourseTagLabelDistinguishesAuditLegacyCustomAndRegular() {
        assertEquals("", customCourseTagLabel(isCustomCourse = false, extraData = emptyList()))
        assertEquals("", customCourseTagLabel(isCustomCourse = false, extraData = listOf(AUDIT_COURSE_EXTRA_TAG)))
        assertEquals("自定义", customCourseTagLabel(isCustomCourse = true, extraData = emptyList()))
        assertEquals("蹭课", customCourseTagLabel(isCustomCourse = true, extraData = listOf(AUDIT_COURSE_EXTRA_TAG)))
        assertFalse(emptyList<String>().hasAuditCourseTag())
    }

    @Test
    fun weekCourseViewCompareToHandlesEmptyWeekListSafely() {
        fun sample(name: String, weekList: List<Int>, isCustom: Boolean, extra: List<String> = emptyList()) =
            WeekCourseView(
                courseName = name,
                weekStr = "",
                weekList = weekList,
                day = DayOfWeek.WEDNESDAY,
                startDayTime = 5,
                endDayTime = 6,
                startTime = LocalTime(14, 0),
                endTime = LocalTime(15, 25),
                courseDayTime = "5-6节",
                courseTime = "14:00 - 15:25",
                location = "4A-206",
                teacher = "教师",
                extraData = extra,
                accountTitle = "",
                isCustomCourse = isCustom,
            )

        val emptyWeeks = sample("空周次课", emptyList(), isCustom = false)
        val normalWeeks = sample("正常课", listOf(6, 7), isCustom = true, extra = listOf(AUDIT_COURSE_EXTRA_TAG))
        val sorted = listOf(normalWeeks, emptyWeeks).sorted()
        assertEquals(listOf("空周次课", "正常课"), sorted.map { it.courseName })
        assertEquals("蹭课", normalWeeks.customTag)
        assertEquals("", emptyWeeks.customTag)
    }
}
