package vip.mystery0.xhu.timetable.nativeui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class NativeRequest(val id: String, val action: String, val payload: JsonObject) {
    companion object {
        fun parse(value: String): NativeRequest {
            require(value.length <= 1_048_576) { "请求内容过长" }
            val root = try {
                Json.parseToJsonElement(value) as? JsonObject
            } catch (_: IllegalArgumentException) {
                null
            } ?: throw IllegalArgumentException("请求格式无效")
            val id = (root["id"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty()
            val action = (root["action"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty()
            require(id.isNotBlank() && id.length <= 128) { "请求标识无效" }
            require(action.isNotBlank() && action.length <= 64) { "操作名称无效" }
            val payload = if ("payload" !in root) JsonObject(emptyMap())
                else root["payload"] as? JsonObject ?: throw IllegalArgumentException("请求参数必须是对象")
            return NativeRequest(id, action, payload)
        }
    }
}

fun displayItem(
    id: String = "", title: String, subtitle: String = "", detail: String = "",
    time: String = "", location: String = "", color: String = "#526F5E",
    status: String = "", badge: String = "", value: String = "", image: String = "", url: String = "",
    actions: JsonArray = JsonArray(emptyList()),
    startTime: String = "", endTime: String = "", date: String = "",
    fields: List<JsonObject> = emptyList(), children: List<JsonObject> = emptyList(), selected: Boolean = false,
    nextCourse: Boolean = false, sourceTag: String = "", customCourse: Boolean = false,
): JsonObject = buildJsonObject {
    put("id", id)
    put("title", title)
    put("subtitle", subtitle)
    put("detail", detail)
    put("time", time)
    put("location", location)
    put("color", color)
    put("status", status)
    put("badge", badge)
    put("value", value)
    put("image", image)
    put("url", url)
    put("actions", actions)
    put("startTime", startTime)
    put("endTime", endTime)
    put("date", date)
    put("fields", JsonArray(fields))
    put("children", JsonArray(children))
    put("selected", selected)
    if (nextCourse) put("nextCourse", true)
    if (sourceTag.isNotEmpty()) put("sourceTag", sourceTag)
    if (customCourse) put("customCourse", true)
}

fun detailField(key: String, label: String, value: String): JsonObject = buildJsonObject {
    put("key", key)
    put("label", label)
    put("value", value)
}
