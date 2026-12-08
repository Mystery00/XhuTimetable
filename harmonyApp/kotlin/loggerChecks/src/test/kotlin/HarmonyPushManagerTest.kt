import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import vip.mystery0.xhu.timetable.config.logger.HarmonyDiagnosticWriter
import kotlinx.coroutines.runBlocking
import vip.mystery0.xhu.timetable.push.HarmonyPushManager
import vip.mystery0.xhu.timetable.push.PushPermissionState
import vip.mystery0.xhu.timetable.push.pushJobErrorMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class HarmonyPushManagerTest {
    @Test
    fun offlineBridgeFailureDoesNotUndoLocalRevocation() = runBlocking {
        var allowed = true
        val manager = HarmonyPushManager({ allowed }) { method ->
            if (method == "revokePush") error("offline")
            "registered"
        }
        assertEquals("registered", manager.registrationId())
        allowed = false
        manager.revoke()
        assertNull(manager.registrationId())
    }

    @Test
    fun diagnosticsKeepRoutesAndOmitSensitivePayloadsAndTheirExceptions() {
        val messages = mutableListOf<String>()
        val sink = object : LogWriter() {
            override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
                messages += message
                throwable?.let { messages += it.toString() }
            }
        }
        val writer = HarmonyDiagnosticWriter(sink)
        for (prefix in listOf("request body: ", "response body: ", "signKey: ", "sign string: ", "sign: ", "decode error message failed, body: ")) {
            writer.log(Severity.Warn, prefix + "private fixture", "XhuTimetable", IllegalStateException("private fixture"))
        }
        writer.log(Severity.Debug, "request: /job/start", "XhuTimetable", null)
        writer.log(Severity.Debug, "response http code: 200", "XhuTimetable", null)
        assertEquals(listOf("request: /job/start", "response http code: 200"), messages)
    }

    @Test
    fun SDKAndServerDiagnosticsCannotReachThePushErrorMessage() {
        val duplicate = "已有进行中的任务，请先取消后再开启"
        assertEquals(duplicate, pushJobErrorMessage(IllegalStateException(duplicate), "请刷新状态"))
        assertEquals("请刷新状态", pushJobErrorMessage(IllegalStateException("$duplicate fake-token"), "请刷新状态"))
    }

    @Test
    fun coldStartWithoutConsentDoesNotTouchPlatformServices() = runBlocking {
        val manager = HarmonyPushManager({ false }) { error("Unexpected platform call") }
        manager.initialize()
        assertNull(manager.registrationId())
        assertNull(manager.refreshRegistrationId())
        assertEquals(PushPermissionState.DENIED, manager.requestPermissionIfNeeded())
    }

    @Test
    fun revokedRegistrationResponseCannotBeReusedAfterNewConsent() = runBlocking {
        var allowed = true
        lateinit var manager: HarmonyPushManager
        manager = HarmonyPushManager({ allowed }) { method ->
            when (method) {
                "getPushRegistrationId" -> {
                    allowed = false
                    manager.revoke()
                    allowed = true
                    "previous-registration"
                }
                "revokePush" -> ""
                "refreshPushRegistrationId" -> "current-registration"
                else -> error("Unexpected platform call")
            }
        }
        assertNull(manager.registrationId())
        assertEquals("current-registration", manager.refreshRegistrationId())
    }

    @Test
    fun missingPermissionOrRevocationWhileWaitingPreventsSubmission() = runBlocking {
        for (answer in listOf("DENIED", "NOT_DETERMINED", "unknown", "GRANTED")) {
            var allowed = true
            var submitted = false
            val manager = HarmonyPushManager({ allowed }) {
                if (answer == "GRANTED") allowed = false
                answer
            }
            assertFailsWith<IllegalStateException> {
                manager.withNotificationPermission { submitted = true }
            }
            assertEquals(false, submitted)
        }
    }

    @Test
    fun grantedPermissionAllowsSubmissionAndEmptyRegistrationIsUnavailable() = runBlocking {
        val manager = HarmonyPushManager({ true }) { method ->
            when (method) {
                "requestPushPermission" -> "GRANTED"
                "getPushRegistrationId", "refreshPushRegistrationId" -> "  "
                else -> error("Unexpected platform call")
            }
        }
        assertNull(manager.registrationId())
        assertNull(manager.refreshRegistrationId())
        assertEquals("submitted", manager.withNotificationPermission { "submitted" })
    }
}
