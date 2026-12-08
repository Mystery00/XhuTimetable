import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import vip.mystery0.xhu.timetable.nativeui.CourseRecordKey
import vip.mystery0.xhu.timetable.nativeui.EditorRecordCache
import vip.mystery0.xhu.timetable.nativeui.ThingRecordKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class EditorRecordCacheTest {
    private data class Record(val title: String, val extra: List<String>)

    @Test
    fun listedCourseCanBeOpenedUpdatedAndDeletedWithoutScanning() = runBlocking {
        val cache = EditorRecordCache<CourseRecordKey, Record>()
        val key = CourseRecordKey("A", 2026, 1, 17)
        val original = Record("原课程", listOf("扩展数据"))
        val page = cache.snapshot()
        cache.remember(page, mapOf(key to original))
        suspend fun find() = cache.find(cache.snapshot(), key) { error("Unexpected scan") }

        assertSame(original, find())
        val updated = find()!!.copy(title = "更新课程")
        cache.updated(cache.snapshot(), key, updated)
        cache.remember(page, mapOf(key to original))
        assertSame(updated, find())
        val beforeDelete = cache.snapshot()
        cache.deleted(beforeDelete, key)
        cache.remember(beforeDelete, mapOf(key to updated))
        assertNull(cache.get(cache.snapshot(), key))
    }

    @Test
    fun courseAccountYearTermAndRecentAccessDetermineReuse() = runBlocking {
        val key = CourseRecordKey("A", 2026, 1, 1)
        val otherYear = key.copy(year = 2025)
        val otherTerm = key.copy(term = 2)
        val otherStudent = key.copy(studentId = "B")
        val cache = EditorRecordCache<CourseRecordKey, String>(3)
        val page = cache.snapshot()
        cache.remember(page, mapOf(key to "原课程", otherYear to "去年课程", otherTerm to "下学期"))
        assertNull(cache.get(page, otherStudent))
        assertEquals("原课程", cache.find(page, key) { error("Unexpected scan") })
        cache.remember(page, mapOf(otherStudent to "其他同学"))
        assertNull(cache.get(page, otherYear))
        assertEquals("下学期", cache.get(page, otherTerm))
        assertEquals("原课程", cache.get(page, key))
        assertEquals("其他同学", cache.get(page, otherStudent))
    }

    @Test
    fun missingThingLoadsOnceAndPreservesTheFullRecord() = runBlocking {
        val cache = EditorRecordCache<ThingRecordKey, Record>()
        val key = ThingRecordKey("B", 17)
        val otherStudent = key.copy(studentId = "A")
        val original = Record("事项", listOf("metadata"))
        val page = cache.snapshot()
        cache.remember(page, mapOf(otherStudent to Record("同编号事项", emptyList())))
        var scans = 0
        suspend fun find() = cache.find(cache.snapshot(), key) { scans++; original }
        assertSame(original, find())
        assertSame(original, find())
        assertEquals(1, scans)
        assertNull(cache.find(page, key.copy(thingId = 99)) { null })
    }

    @Test
    fun pageOnlySkipsRecordsChangedSinceItStarted() {
        val cache = EditorRecordCache<ThingRecordKey, String>(3)
        val key = ThingRecordKey("A", 15)
        val unchanged = key.copy(studentId = "B")
        val removed = key.copy(thingId = 16)
        val page = cache.snapshot()
        cache.updated(page, key, "已更新")
        cache.deleted(page, removed)
        cache.remember(page, mapOf(key to "旧标题", unchanged to "同学事项", removed to "已删除"))
        assertEquals("已更新", cache.get(page, key))
        assertEquals("同学事项", cache.get(page, unchanged))
        assertNull(cache.get(page, removed))
    }

    @Test
    fun veryOldPageCannotRestoreADeletionAfterMutationHistoryIsEvicted() {
        val cache = EditorRecordCache<ThingRecordKey, String>(2)
        val page = cache.snapshot()
        val key = ThingRecordKey("A", 15)
        cache.deleted(page, key)
        cache.deleted(page, key.copy(thingId = 16))
        cache.deleted(page, key.copy(thingId = 17))
        cache.remember(page, mapOf(key to "旧项"))
        assertNull(cache.get(page, key))
        cache.remember(cache.snapshot(), mapOf(key to "新项"))
        assertEquals("新项", cache.get(page, key))
    }

    @Test
    fun completeCoursePageDropsOnlyMissingRowsInItsSemesterAndPreventsTheirReturn() {
        val cache = EditorRecordCache<CourseRecordKey, String>()
        val key = CourseRecordKey("A", 2026, 1, 1)
        val changed = key.copy(courseId = 2)
        val kept = key.copy(courseId = 3)
        val otherTerm = key.copy(term = 2)
        val page = cache.snapshot()
        cache.remember(page, mapOf(key to "旧课程", changed to "原标题", kept to "仍在", otherTerm to "下学期"))
        cache.updated(page, changed, "新标题")
        cache.remember(page, mapOf(kept to "刷新")) {
            it.studentId == "A" && it.year == 2026 && it.term == 1
        }
        cache.remember(page, mapOf(key to "旧课程"))
        assertNull(cache.get(page, key))
        assertEquals("新标题", cache.get(page, changed))
        assertEquals("刷新", cache.get(page, kept))
        assertEquals("下学期", cache.get(page, otherTerm))
    }

    @Test
    fun emptyCompletePageAlsoDiscardsAnOutstandingLookupFromThatAccount() = runBlocking {
        val cache = EditorRecordCache<ThingRecordKey, String>()
        val key = ThingRecordKey("A", 15)
        val page = cache.snapshot()
        assertNull(cache.find(page, key) {
            cache.remember(page, emptyMap()) { it.studentId == "A" }
            "旧事项"
        })
        assertNull(cache.get(page, key))
    }

    @Test
    fun inFlightFallbackUsesTheSuccessfulUpdate() = runBlocking {
        val cache = EditorRecordCache<ThingRecordKey, String>()
        val key = ThingRecordKey("A", 15)
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val lookup = async {
            cache.find(cache.snapshot(), key) {
                started.complete(Unit)
                finish.await()
                "旧版"
            }
        }
        started.await()
        cache.updated(cache.snapshot(), key, "新版")
        finish.complete(Unit)
        assertEquals("新版", lookup.await())
        assertEquals("新版", cache.get(cache.snapshot(), key))
    }

    @Test
    fun inFlightFallbackSurvivesUnrelatedWritesAndRejectsItsOwnDeletion() = runBlocking {
        val cache = EditorRecordCache<ThingRecordKey, String>()
        val key = ThingRecordKey("A", 15)
        val otherStudent = key.copy(studentId = "B")
        val snapshot = cache.snapshot()
        assertEquals("有效事项", cache.find(snapshot, key) {
            cache.updated(snapshot, otherStudent, "其他同学的修改")
            "有效事项"
        })
        cache.deleted(snapshot, key)
        assertNull(cache.find(snapshot, key) {
            cache.deleted(snapshot, key)
            "删除前的事项"
        })
        assertNull(cache.get(snapshot, key))
    }

    @Test
    fun sameKeyWritesWaitAndFailureLeavesTheOriginalAvailableForRetry() = runBlocking {
        val cache = EditorRecordCache<ThingRecordKey, String>()
        val key = ThingRecordKey("A", 15)
        val snapshot = cache.snapshot()
        cache.remember(snapshot, mapOf(key to "原记录"))
        val finish = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                cache.withWrite(snapshot, key) {
                    finish.await()
                    error("Write failed")
                }
            }
        }
        val retry = async(start = CoroutineStart.UNDISPATCHED) {
            cache.withWrite(snapshot, key) {
                cache.find(snapshot, key) { error("Unexpected scan") }
            }
        }
        val other = async(start = CoroutineStart.UNDISPATCHED) {
            cache.withWrite(snapshot, key.copy(studentId = "B")) { "独立修改" }
        }
        assertFalse(retry.isCompleted)
        assertTrue(other.isCompleted)
        assertEquals("独立修改", other.await())
        finish.complete(Unit)
        assertEquals("Write failed", first.await().exceptionOrNull()?.message)
        assertEquals("原记录", retry.await())
    }

    @Test
    fun newSessionCanWriteWhileAnOldWriteFinishesAndItsQueuedRetryExpires() = runBlocking {
        val cache = EditorRecordCache<ThingRecordKey, String>()
        val key = ThingRecordKey("A", 15)
        val old = cache.snapshot()
        val finish = CompletableDeferred<Unit>()
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            cache.withWrite(old, key) { finish.await() }
        }
        var entered = false
        val retry = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching { cache.withWrite(old, key) { entered = true } }
        }
        cache.clear()
        val fresh = async(start = CoroutineStart.UNDISPATCHED) {
            cache.withWrite(cache.snapshot(), key) { "新会话" }
        }
        assertTrue(fresh.isCompleted)
        assertEquals("新会话", fresh.await())
        finish.complete(Unit)
        first.await()
        assertFalse(retry.await().isSuccess)
        assertFalse(entered)
        assertFalse(runCatching { cache.withWrite(old, null) { entered = true } }.isSuccess)
        assertFalse(entered)
    }

    @Test
    fun clearDiscardsInFlightLookupsPagesAndWritesFromThePreviousSession() = runBlocking {
        val cache = EditorRecordCache<ThingRecordKey, String>()
        val key = ThingRecordKey("A", 15)
        val oldSession = cache.snapshot()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val lookup = async {
            cache.find(oldSession, key) {
                started.complete(Unit)
                finish.await()
                "旧事项"
            }
        }
        started.await()
        cache.clear()
        cache.remember(cache.snapshot(), mapOf(key to "新会话事项"))
        cache.remember(oldSession, mapOf(key to "旧页"))
        cache.updated(oldSession, key, "旧编辑")
        cache.deleted(oldSession, key)
        finish.complete(Unit)
        assertNull(lookup.await())
        assertNull(cache.find(oldSession, key) { error("Unexpected scan") })
        assertEquals("新会话事项", cache.get(cache.snapshot(), key))
    }
}
