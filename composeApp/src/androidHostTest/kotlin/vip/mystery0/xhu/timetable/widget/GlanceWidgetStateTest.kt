package vip.mystery0.xhu.timetable.widget

import co.touchlab.kermit.CommonWriter
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import vip.mystery0.xhu.timetable.config.store.User
import vip.mystery0.xhu.timetable.model.Gender
import vip.mystery0.xhu.timetable.model.UserInfo
import vip.mystery0.xhu.timetable.ui.widget.state.loadTodayGlanceState
import vip.mystery0.xhu.timetable.ui.widget.state.loadWeekGlanceState
import java.util.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlin.time.Instant

class GlanceWidgetStateTest {
    private val previousWriters = Logger.config.logWriterList

    @BeforeTest
    fun useHostLogger() {
        Logger.setLogWriters(CommonWriter())
    }

    @AfterTest
    fun restoreLogger() {
        Logger.setLogWriters(previousWriters)
    }

    private val user = User("A", "", "", UserInfo("", "", Gender.UNKNOWN, 2026, "", "", "", ""))
    private val now = Instant.parse("2026-09-06T16:30:00Z")
    private val snapshot = WidgetSnapshot(
        generatedAtMillis = now.toEpochMilliseconds(),
        validUntilMillis = now.toEpochMilliseconds() + 86_400_000L,
        state = "ready",
        days = listOf(
            WidgetSnapshotDay("2026-09-06", 0, emptyList()),
            WidgetSnapshotDay(
                "2026-09-07", 1, listOf(
                    WidgetSnapshotItem("课程", "", 1, Long.MAX_VALUE, 1, 2, 0, "08:00–09:40", "course"),
                ),
            ),
        ),
    )

    @Test
    fun westernDeviceZoneStillSelectsBeijingMondayForAllWidgets() = runBlocking {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            val today = loadTodayGlanceState(now, { listOf(user) }, { snapshot })
            assertEquals("2026-09-07", today.date.toString())
            assertEquals("第1周", today.weekBadgeText)
            assertEquals("课程", today.nextCourse?.courseName)
            assertNull(today.syncPrompt)

            val week = loadWeekGlanceState(now, { listOf(user) }, { date ->
                assertEquals(LocalDate(2026, 9, 7), date)
                1
            }, { _, users ->
                assertEquals(listOf(user), users)
                emptyList()
            })
            assertEquals(today.date, week.date)
            assertEquals(today.date, week.startDate)
            assertEquals("第1周", week.weekBadgeText)
        } finally {
            TimeZone.setDefault(previous)
        }
    }

    @Test
    fun loggedOutWidgetsSkipEveryScheduleReadAndPromptForSync() = runBlocking {
        val today = loadTodayGlanceState(now, { emptyList() }) { throw AssertionError("unexpected snapshot read") }
        val week = loadWeekGlanceState(
            now, { emptyList() },
            { throw AssertionError("unexpected week read") },
            { _, _ -> throw AssertionError("unexpected schedule read") },
        )
        assertTrue(today.isLoggedOut)
        assertTrue(week.isLoggedOut)
        assertEquals("未登录", today.weekBadgeText)
        assertEquals("未登录", week.weekBadgeText)
        assertEquals("打开西瓜课表同步课程", today.syncPrompt)
        assertEquals(today.syncPrompt, week.syncPrompt)
    }

    @Test
    fun validEmptySchedulesShowTheSemesterBadgeWithoutASyncPrompt() = runBlocking {
        for ((weekNumber, badge) in listOf(0 to "未开学", 1 to "第1周", 20 to "第20周", 21 to "已结课")) {
            val today = loadTodayGlanceState(now, { listOf(user) }) {
                snapshot.copy(days = listOf(WidgetSnapshotDay("2026-09-07", weekNumber, emptyList())))
            }
            assertEquals(badge, today.weekBadgeText)
            assertNull(today.syncPrompt)
            assertNull(today.nextCourse)

            val week = loadWeekGlanceState(now, { listOf(user) }, { weekNumber }, { _, _ -> emptyList() })
            assertEquals(badge, week.weekBadgeText)
            assertNull(week.syncPrompt)
        }
    }

    @Test
    fun accountSwitchDiscardsOldScheduleButReorderedAccountsRemainValid() = runBlocking {
        val other = user.copy(studentId = "B")
        var users = listOf(user)
        val switched = loadTodayGlanceState(now, { users }) {
            users = listOf(other)
            snapshot
        }
        assertEquals("待同步", switched.weekBadgeText)
        assertNull(switched.nextCourse)

        users = listOf(user, other)
        val reordered = loadTodayGlanceState(now, { users }) {
            users = users.reversed()
            snapshot
        }
        assertEquals("课程", reordered.nextCourse?.courseName)
    }

    @Test
    fun snapshotFailureAndMissingDayPromptForSync() = runBlocking {
        val failed = loadTodayGlanceState(now, { listOf(user) }, { error("read failed") })
        val missing = loadTodayGlanceState(now, { listOf(user) }, { snapshot.copy(days = emptyList()) })
        val expired = loadTodayGlanceState(now, { listOf(user) }) {
            snapshot.copy(validUntilMillis = now.toEpochMilliseconds())
        }
        for (state in listOf(failed, missing, expired)) {
            assertEquals("待同步", state.weekBadgeText)
            assertNotNull(state.syncPrompt)
            assertNull(state.nextCourse)
        }
        assertFailsWith<CancellationException> {
            loadTodayGlanceState(now, { listOf(user) }, { throw CancellationException() })
        }
        Unit
    }

    @Test
    fun logoutDuringReadDiscardsCoursesAndWeekReadFailurePromptsForSync() = runBlocking {
        var users = listOf(user)
        val today = loadTodayGlanceState(now, { users }, {
            users = emptyList()
            snapshot
        })
        assertEquals("未登录", today.weekBadgeText)
        assertNull(today.nextCourse)

        users = listOf(user)
        val failedDuringLogout = loadTodayGlanceState(now, { users }) {
            users = emptyList()
            error("schedule read failed during logout")
        }
        assertTrue(failedDuringLogout.isLoggedOut)

        val week = loadWeekGlanceState(now, { listOf(user) }, { 1 }, { _, _ -> error("read failed") })
        assertEquals("待同步", week.weekBadgeText)
        assertNotNull(week.syncPrompt)
        assertFalse(week.hasData)
    }
}
