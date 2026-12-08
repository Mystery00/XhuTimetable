import vip.mystery0.xhu.timetable.nativeui.NativeStartupState
import vip.mystery0.xhu.timetable.nativeui.StartupPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeStartupStateTest {
    @Test
    fun noSessionRetriesFromTheStartupFailurePage() {
        val initial = NativeStartupState()
        assertEquals(StartupPhase.PRIVACY, initial.phase)
        assertFalse(initial.canShowTermAlert)
        val loading = initial.begin()
        assertEquals(StartupPhase.LOADING, loading.phase)
        assertFalse(loading.canShowTermAlert)

        val failed = loading.finish("离线", hasLocalSession = false)
        assertEquals(StartupPhase.ERROR, failed.phase)
        assertEquals("离线", failed.error)
        assertTrue(failed.canRetry)
        assertTrue(failed.canShowTermAlert)
        val retry = failed.begin()
        assertEquals(StartupPhase.LOADING, retry.phase)
        assertFalse(retry.canRetry)
        assertFalse(retry.canShowTermAlert)

        val success = retry.finish("", hasLocalSession = false)
        assertEquals(StartupPhase.READY, success.phase)
        assertEquals("", success.error)
        assertTrue(success.canShowTermAlert)
        assertFalse(success.canRetry)
    }

    @Test
    fun localSessionRemainsUsableWhileStartupRetriesInPlace() {
        val offline = NativeStartupState().begin().finish("无网络", hasLocalSession = true)
        assertEquals(StartupPhase.READY, offline.phase)
        assertTrue(offline.canRetry)
        val pending = offline.begin()
        assertEquals(StartupPhase.READY, pending.phase)
        assertEquals("无网络", pending.error)
        assertTrue(pending.retrying)
        assertFalse(pending.canShowTermAlert)
        assertFalse(pending.canRetry)

        val failedAgain = pending.finish("连接超时", hasLocalSession = true)
        assertEquals("连接超时", failedAgain.error)
        assertFalse(failedAgain.retrying)
        assertTrue(failedAgain.canRetry)
        val success = failedAgain.begin().finish("", hasLocalSession = true)
        assertEquals(StartupPhase.READY, success.phase)
        assertEquals("", success.error)
        assertFalse(success.retrying)
        assertFalse(success.canRetry)
        assertTrue(success.canShowTermAlert)
    }
}
