package vip.mystery0.xhu.timetable.push

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException

internal class HarmonyPushManager(
    private val consentGranted: () -> Boolean,
    private val platformCall: suspend (String) -> String,
) : PushManager {
    private var generation = 0L

    override suspend fun initialize() {
        if (consentGranted()) platformCall("initializePush")
    }

    suspend fun revoke() {
        generation++
        try {
            platformCall("revokePush")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 本地授权已撤销，宿主或厂商服务不可用时仍应回到隐私引导页。
            Logger.w("Push shutdown unavailable after privacy withdrawal")
        }
    }

    override suspend fun requestPermissionIfNeeded(): PushPermissionState {
        val result = callWithConsent("requestPushPermission")
        return PushPermissionState.entries.firstOrNull { it.name == result } ?: PushPermissionState.DENIED
    }

    override suspend fun registrationId(): String? = callWithConsent("getPushRegistrationId")

    override suspend fun refreshRegistrationId(): String? = callWithConsent("refreshPushRegistrationId")

    private suspend fun callWithConsent(method: String): String? {
        if (!consentGranted()) return null
        val started = generation
        val value = platformCall(method)
        // 授权弹窗或注册回调返回时，用户可能已经撤回甚至重新授予了同意。
        return value.takeIf { started == generation && consentGranted() && it.isNotBlank() }
    }

    suspend fun <T> withNotificationPermission(submit: suspend () -> T): T {
        check(requestPermissionIfNeeded() == PushPermissionState.GRANTED) {
            "通知权限未开启，请在系统设置中允许西瓜课表发送通知后重试"
        }
        return submit()
    }
}
