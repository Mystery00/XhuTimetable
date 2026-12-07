import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import vip.mystery0.xhu.timetable.config.logger.DiagnosticLogPolicy

class DiagnosticLogPolicyTest {
    private val id = "a1234567-1234-4321-8123-123456789abc"

    @Test
    fun acceptsOnlyOwnedBasenames() {
        for (name in listOf("runtime.log", "runtime-$id.log", "crash-$id.log")) {
            assertTrue(DiagnosticLogPolicy.isLog(name))
        }
        for (name in listOf("../runtime.log", "private.log", "/runtime.log", "crash-$id.log.tmp", "crash-x.log")) {
            assertFalse(DiagnosticLogPolicy.isLog(name))
        }
    }

    @Test
    fun retainsRecentCrashEvenWhenRuntimeLogsRotateFrequently() {
        val now = 1700000000000L
        val history = (0..5).associate { n ->
            "runtime-${id.dropLast(1)}$n.log" to now - n
        } + mapOf("crash-$id.log" to now - 6, "unknown" to 0L, "runtime.log" to 0L)
        assertEquals(setOf("runtime-${id.dropLast(1)}5.log", "runtime.log"),
            DiagnosticLogPolicy.toRemove(history, now).toSet())
    }

    @Test
    fun expiresLogsAndOnlyOwnedExportArtifacts() {
        val now = 1700000000000L
        assertEquals(listOf("crash-$id.log"), DiagnosticLogPolicy.toRemove(mapOf("crash-$id.log" to 0L), now))
        assertTrue(DiagnosticLogPolicy.isExpiredExport("log-$id.zip", 0, now))
        assertTrue(DiagnosticLogPolicy.isExpiredExport(id, 0, now))
        assertFalse(DiagnosticLogPolicy.isExpiredExport("log-$id.zip", now, now))
        assertFalse(DiagnosticLogPolicy.isExpiredExport("../$id", 0, now))
    }
}
