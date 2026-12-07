package vip.mystery0.xhu.timetable.nativeui

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

internal fun calendarEventPayload(
    title: String, start: Instant, end: Instant, location: String, description: String,
    allDay: Boolean, attenders: List<String>,
): JsonObject = buildJsonObject {
    require(end >= start) { "日程「$title」的结束时间早于开始时间" }
    put("title", title)
    put("startTime", start.toEpochMilliseconds())
    put("endTime", end.toEpochMilliseconds())
    put("location", location)
    put("isAllDay", allDay)
    put("description", listOfNotNull(
        description.takeIf { it.isNotBlank() },
        attenders.takeIf { it.isNotEmpty() }?.joinToString("、", prefix = "相关人员："),
    ).joinToString("\n"))
}
