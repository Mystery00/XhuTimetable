package vip.mystery0.xhu.timetable.nativeui

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal suspend fun readDiagnosticSummary(read: suspend () -> String): String = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    "暂时无法读取"
}

internal suspend fun runDeveloperSettingsAction(
    action: String,
    payload: JsonObject,
    developerMode: Boolean,
    deviceId: () -> String,
    platformCall: suspend (String, String) -> String,
) {
    check(developerMode) { "请先启用开发者模式" }
    when (action) {
        "copyDeviceId" -> platformCall("copyText", deviceId())
        "testCrash" -> {
            require(payload["confirmed"] == JsonPrimitive(true)) { "请先确认测试崩溃" }
            platformCall("testCrash", "")
        }
        else -> error("未知的开发者操作")
    }
}
