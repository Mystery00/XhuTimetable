package vip.mystery0.xhu.timetable.nativeui

import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import vip.mystery0.xhu.timetable.utils.dateFormatter

internal fun termStartSettingResult(selected: LocalDate, saved: LocalDate): JsonElement {
    if (selected == saved) return JsonNull
    return buildJsonObject { put("message", "已自动调整为所在周周一：${saved.format(dateFormatter)}") }
}
