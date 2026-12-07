package vip.mystery0.xhu.timetable.nativeui

import kotlinx.datetime.*
import kotlinx.serialization.Serializable

internal data class ReminderCourse(
    val studentId: String, val key: String, val name: String, val weeks: List<Int>,
    val day: DayOfWeek, val firstSlot: Int, val lastSlot: Int,
    val start: String, val end: String, val location: String,
)

@Serializable
internal data class ReminderExam(val date: LocalDate, val name: String, val time: String, val location: String)

@Serializable
internal data class PlannedReminder(
    val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int,
    val title: String, val content: String, val type: String,
)

internal fun activeReminderTime(time: LocalTime?, notifyCourse: Boolean, notifyExam: Boolean): LocalTime? =
    time?.takeIf { notifyCourse || notifyExam }

private fun courseLines(courses: List<ReminderCourse>, date: LocalDate, termStart: LocalDate): List<String> {
    if (date < termStart) return emptyList()
    val week = termStart.daysUntil(date) / 7 + 1
    return courses.filter { week in it.weeks && it.day == date.dayOfWeek }
        .groupBy { it.studentId }.values.flatMap { accountCourses ->
            val merged = mutableListOf<ReminderCourse>()
            for (course in accountCourses.sortedBy { it.firstSlot }) {
                val previous = merged.lastOrNull()
                if (previous != null && previous.key == course.key && previous.lastSlot + 1 == course.firstSlot) {
                    merged[merged.lastIndex] = previous.copy(lastSlot = course.lastSlot, end = course.end)
                } else {
                    merged.add(course)
                }
            }
            merged
        }.sortedBy { it.firstSlot }.map { "${it.name}  ${it.start} - ${it.end} at ${it.location}" }
}

internal fun reminderPlan(
    now: LocalDateTime, time: LocalTime, termStart: LocalDate,
    courses: List<ReminderCourse>, exams: List<ReminderExam>,
): List<PlannedReminder> = buildList {
    val minute = LocalTime(time.hour, time.minute)
    val first = if (now.time < minute) now.date else now.date.plus(1, DateTimeUnit.DAY)
    // 每个触发日最多各有一条课程和考试提醒，七天窗口最多占用十四个系统名额。
    repeat(7) { offset ->
        val fire = first.plus(offset, DateTimeUnit.DAY)
        val tomorrow = fire.plus(1, DateTimeUnit.DAY)
        fun addSummary(type: String, title: String, lines: List<String>) {
            if (lines.isEmpty()) return
            add(PlannedReminder(fire.year, fire.month.number, fire.day, minute.hour, minute.minute,
                title, lines.joinToString("\n", postfix = "\n具体详情请点击查看"), type))
        }
        val classes = courseLines(courses, tomorrow, termStart)
        addSummary("course", "您明天有${classes.size}节课要上哦~", classes)
        val tests = exams.filter { it.date == tomorrow }.sortedBy { it.time }
            .map { "${it.name} 时间：${it.time} 地点：${it.location}" }
        addSummary("exam", "您明天有${tests.size}门考试，记得带上学生证和文具哦~", tests)
    }
}
