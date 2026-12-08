import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import vip.mystery0.xhu.timetable.nativeui.readDiagnosticSummary
import vip.mystery0.xhu.timetable.nativeui.runDeveloperSettingsAction

class DeveloperSettingsActionTest {
    private val calls = mutableListOf<Pair<String, String>>()

    @Test
    fun damagedDiagnosticDataIsIsolatedAndCancellationPropagates() = runBlocking {
        assertEquals("暂时无法读取", readDiagnosticSummary { error("Invalid diagnostic data") })
        assertEquals("允许展示", readDiagnosticSummary { "允许展示" })
        assertFailsWith<CancellationException> {
            readDiagnosticSummary { throw CancellationException() }
        }
        Unit
    }

    private fun runAction(action: String, developer: Boolean, payload: String = "{}") = runBlocking {
        runDeveloperSettingsAction(action, Json.parseToJsonElement(payload).jsonObject, developer, {
            check(developer && action == "copyDeviceId")
            "hmos-test-installation"
        }) { method, value ->
            calls += method to value
            ""
        }
    }

    @Test
    fun disabledModeRejectsBothActionsBeforeAccessingThePlatform() {
        assertFailsWith<IllegalStateException> { runAction("copyDeviceId", false) }
        assertFailsWith<IllegalStateException> { runAction("testCrash", false, """{"confirmed":true}""") }
        assertEquals(emptyList(), calls)
    }

    @Test
    fun copiesThePublicInstallationIdentifier() {
        runAction("copyDeviceId", true, """{"text":"untrusted"}""")
        assertEquals(listOf("copyText" to "hmos-test-installation"), calls)
    }

    @Test
    fun onlyBooleanConfirmationCanTriggerThePlatformCrash() {
        for (payload in listOf("{}", """{"confirmed":false}""", """{"confirmed":"true"}""")) {
            assertFailsWith<IllegalArgumentException> { runAction("testCrash", true, payload) }
        }
        assertEquals(emptyList(), calls)
        runAction("testCrash", true, """{"confirmed":true}""")
        assertEquals(listOf("testCrash" to ""), calls)
    }
}
