package vip.mystery0.xhu.timetable.ui.component

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckUpdateDownloadStateTest {
    @AfterTest
    fun clearProgress() = resetDownloadState()

    @Test
    fun pendingPatchBlocksFullDownloadUntilFailureAllowsRetry() {
        assertTrue(markDownloadStarting(1L, patch = true))
        assertFalse(markDownloadStarting(1L, patch = false))
        updateStatus(1L, "增量包校验失败", patch = true, downloading = false, failed = true)
        assertTrue(markDownloadStarting(1L, patch = false))
        assertFalse(markDownloadStarting(1L, patch = false))
    }

    @Test
    fun anotherVersionsProgressAndFailureAreNotPresentedAsThisVersions() {
        val previous = DownloadUpdateState(versionId = 1L, downloading = true, progress = 42)
        assertEquals(previous, previous.forVersion(1L))
        val busy = previous.forVersion(2L)
        assertTrue(busy.downloading && busy.indeterminate)
        assertTrue("其他版本" in busy.status)
        val failure = previous.copy(downloading = false, failed = true, status = "校验失败")
        assertEquals(failure, failure.forVersion(1L))
        assertEquals(DownloadUpdateState(), failure.forVersion(2L))
    }
}
