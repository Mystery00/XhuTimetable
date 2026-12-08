package vip.mystery0.xhu.timetable.push

import vip.mystery0.xhu.timetable.config.store.GlobalCacheStore
import vip.mystery0.xhu.timetable.nativeui.NativeCore
import vip.mystery0.xhu.timetable.platform.ArkTsBridge

internal val harmonyPushManager = HarmonyPushManager({ GlobalCacheStore.allowPrivacy }) { method ->
    ArkTsBridge.call(method, "")
}

actual val pushManager: PushManager = harmonyPushManager

actual fun initPush() = NativeCore.initializePush()
