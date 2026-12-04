package vip.mystery0.xhu.timetable.model.request

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.isoDayNumber
import kotlinx.serialization.Serializable

const val AUDIT_COURSE_EXTRA_TAG = "来源：蹭课"

fun List<String>.hasAuditCourseTag(): Boolean = any { it.contains("蹭课") }

fun customCourseTagLabel(isCustomCourse: Boolean, extraData: List<String>): String = when {
    !isCustomCourse -> ""
    extraData.hasAuditCourseTag() -> "蹭课"
    else -> "自定义"
}

@Serializable
data class CustomCourseRequest(
    val courseName: String,
    val weekList: List<Int>,
    val dayIndex: Int,
    val startDayTime: Int,
    val endDayTime: Int,
    val location: String,
    val teacher: String,
    val extraData: List<String>?,
    var year: Int,
    var term: Int,
) {
    fun withAuditCourseTag(): CustomCourseRequest {
        val current = extraData.orEmpty()
        if (current.hasAuditCourseTag()) return this
        return copy(extraData = current + AUDIT_COURSE_EXTRA_TAG)
    }

    companion object {
        fun buildOf(
            courseName: String,
            weekList: List<Int>,
            day: DayOfWeek,
            startDayTime: Int,
            endDayTime: Int,
            location: String,
            teacher: String,
            extraData: List<String> = emptyList(),
        ): CustomCourseRequest =
            CustomCourseRequest(
                courseName,
                weekList,
                day.isoDayNumber,
                startDayTime,
                endDayTime,
                location,
                teacher,
                extraData,
                0,
                0,
            )
    }
}