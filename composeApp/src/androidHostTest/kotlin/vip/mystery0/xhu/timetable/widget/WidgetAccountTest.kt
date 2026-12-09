package vip.mystery0.xhu.timetable.widget

import co.touchlab.kermit.Logger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import vip.mystery0.xhu.timetable.config.store.EventBus
import vip.mystery0.xhu.timetable.config.store.StoredAccounts
import vip.mystery0.xhu.timetable.config.store.User
import vip.mystery0.xhu.timetable.model.Gender
import vip.mystery0.xhu.timetable.model.UserInfo
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WidgetAccountTest {
    private val logWriters = Logger.config.logWriterList
    private val main = user("main")
    private val other = user("other")

    @BeforeTest
    fun disableAndroidLogcat() {
        // JVM 测试宿主没有系统 Logcat。
        Logger.setLogWriters(emptyList())
    }

    @AfterTest
    fun restoreLogWriters() {
        Logger.setLogWriters(logWriters)
    }

    private fun user(id: String) = User(id, "", "", UserInfo(id, "", Gender.UNKNOWN, 2026, "", "", "", ""))

    private class MemoryAccounts {
        val values = mutableMapOf<String, String>()
        var index = emptySet<String>()
        var indexWrites = 0
        var corruptIndex = false
        val accounts = StoredAccounts(
            readString = { key -> values[key].orEmpty() },
            writeString = { key, value ->
                if (value == null) values.remove(key) else values[key] = value
            },
            readIndex = {
                if (corruptIndex) throw SerializationException("Malformed index")
                index
            },
            writeIndex = {
                index = it
                corruptIndex = false
                indexWrites++
            },
        )
    }

    @Test
    fun repairsMissingMainOnceAndIgnoresBrokenEntries() = runBlocking {
        val store = MemoryAccounts()
        store.accounts.login(main)
        store.accounts.login(other)
        store.index = linkedSetOf("missing", "bad", "wrong", other.studentId)
        store.values["user_bad"] = "{"
        store.values["user_wrong"] = Json.encodeToString(other)
        val beforeWrites = store.indexWrites
        val beforeEvent = EventBus.flow.replayCache.lastOrNull()
        repeat(2) {
            assertEquals(listOf(other, main), store.accounts.loggedUserList())
        }
        assertTrue(main.studentId in store.index)
        assertEquals(beforeWrites + 1, store.indexWrites)
        assertSame(beforeEvent, EventBus.flow.replayCache.lastOrNull())
    }

    @Test
    fun corruptMainFallsBackOnlyToReadableIndexedAccounts() = runBlocking {
        val store = MemoryAccounts()
        store.accounts.login(main)
        store.accounts.login(other)
        store.values["user_main"] = "{"
        assertEquals(other, store.accounts.getMainUser())
        assertEquals(other.studentId, store.values["mainUser"])
        store.values.remove("user_other")
        assertNull(store.accounts.getMainUser())
        assertNull(store.values["mainUser"])
        assertTrue(store.accounts.loggedUserList().isEmpty())
    }

    @Test
    fun rebuildsUnreadableIndexOnlyForAnExistingMainAccount() = runBlocking {
        val store = MemoryAccounts()
        store.accounts.login(main)
        store.corruptIndex = true
        assertEquals(listOf(main), store.accounts.loggedUserList())
        assertEquals(setOf(main.studentId), store.index)
        assertTrue(!store.corruptIndex)
        store.index = emptySet()
        store.values.remove("user_main")
        assertTrue(store.accounts.loggedUserList().isEmpty())
        assertTrue(store.index.isEmpty())
    }

    @Test
    fun logoutAndConcurrentIndexRepairCannotRestoreTheSession() = runBlocking {
        val store = MemoryAccounts()
        store.accounts.login(main)
        store.index = emptySet()
        coroutineScope {
            launch { repeat(12) { store.accounts.loggedUserList() } }
            launch { assertTrue(store.accounts.logout(main.studentId)) }
            launch { store.accounts.login(other) }
        }
        // 模拟登出前开始、登出后才完成的资料刷新和账号切换。
        store.accounts.updateUser(main)
        store.accounts.setMainUser(main.studentId)
        assertNull(store.values["user_main"])
        assertEquals(setOf(other.studentId), store.index)
        assertEquals(other, store.accounts.getMainUser())
        assertEquals(listOf(other), store.accounts.loggedUserList())
        assertTrue(store.accounts.logout(other.studentId))
        assertTrue(store.accounts.loggedUserList().isEmpty())
        assertNull(store.accounts.getMainUser())
    }

    @Test
    fun widgetsFallBackToMainAndRespectAccountMode() = runBlocking {
        for (multiAccount in listOf(false, true)) {
            assertEquals(listOf(main), WidgetSnapshotRepo.selectUsers(emptyList(), multiAccount) { main })
            assertTrue(WidgetSnapshotRepo.selectUsers(emptyList(), multiAccount) { null }.isEmpty())
        }
        val users = listOf(other, main)
        assertEquals(listOf(main), WidgetSnapshotRepo.selectUsers(users, false) { main })
        assertEquals(users, WidgetSnapshotRepo.selectUsers(users, true) { error("不需要读取主账号") })
        assertEquals("loggedOut", WidgetSnapshotRepo.generate(emptyList()).state)
    }
}
