package vip.mystery0.xhu.timetable.nativeui

import co.touchlab.kermit.Logger
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import vip.mystery0.xhu.timetable.base.BaseDataRepo
import vip.mystery0.xhu.timetable.config.store.*
import vip.mystery0.xhu.timetable.platform.ArkTsBridge
import vip.mystery0.xhu.timetable.repository.AggregationRepo
import vip.mystery0.xhu.timetable.repository.ExamRepo
import vip.mystery0.xhu.timetable.utils.now
import vip.mystery0.xhu.timetable.utils.sha256

internal object NativeReminders : BaseDataRepo {
    private val mutex = Mutex()
    private val publicationMutex = Mutex()
    private const val OWNER_KEY = "harmonyReminderOwner"

    private data class Settings(
        val year: Int, val term: Int, val start: LocalDate, val time: LocalTime?,
        val course: Boolean, val exam: Boolean, val multiAccount: Boolean,
    )

    private class Source(val config: Settings, val main: User, val users: List<User>, val time: LocalTime) {
        val owner = "${main.studentId}|${users.map { it.studentId }.sorted().joinToString(",")}|${config.year}|${config.term}".sha256()
    }

    @Serializable
    private data class ExamCache(val fetched: LocalDate?, val items: List<ReminderExam>)

    suspend fun sync(refreshExams: Boolean, refreshCourses: Boolean = false) =
        mutex.withLock { rebuild(refreshExams, refreshCourses) }

    suspend fun editSettings(change: suspend () -> Unit, rollback: suspend () -> Unit) = mutex.withLock {
        try {
            change()
            rebuild(false, false)
        } catch (failure: Exception) {
            // 发布可能只完成了一部分。恢复先前设置，再用旧设置对账系统实际持有的提醒。
            withContext(NonCancellable) {
                try {
                    rollback()
                    rebuild(false, false)
                } catch (recovery: Exception) {
                    Logger.w("Failed to restore reminder settings and schedule", recovery)
                }
            }
            throw failure
        }
    }

    private suspend fun currentSource(): Source? {
        if (!getCacheStore { allowPrivacy }) return null
        val config = getConfigStore {
            Settings(nowYear, nowTerm, termStartDate, notifyTime, notifyCourse, notifyExam, multiAccountMode)
        }
        val time = activeReminderTime(config.time, config.course, config.exam) ?: return null
        val main = UserStore.getMainUser() ?: return null
        val users = if (config.multiAccount) UserStore.loggedUserList() else listOf(main)
        return Source(config, main, users, time)
    }

    // 账号变更只等待已开始的系统发布；后台考试或课表取数不持有发布锁。
    suspend fun clearOutdated() = withContext(NonCancellable) {
        publicationMutex.withLock { clearPrevious(currentSource()?.owner) }
    }

    private suspend fun clearPrevious(owner: String?) {
        val previous = getCacheStore { Store.CacheStore.getConfiguration(OWNER_KEY, "") }
        if (previous.isNotEmpty() && previous != owner) replace(emptyList(), "")
    }

    private suspend fun rebuild(refreshExams: Boolean, refreshCourses: Boolean) {
        val source = publicationMutex.withLock {
            currentSource().also {
                if (it == null) replace(emptyList(), "") else clearPrevious(it.owner)
            }
        } ?: return
        val config = source.config
        val owner = source.owner
        val customSyncKey = "harmonyReminderCourses-" + owner
        val hidden = config.course && !getConfigStore { showCustomCourseOnWeek }
        if (hidden && refreshCourses) setCacheStore { Store.CacheStore.removeConfiguration(customSyncKey) }
        val exams = if (config.exam) examList(source.main, config, refreshExams) else emptyList()
        val courses = if (config.course) {
            // 首页隐藏自定义课程时，它的刷新不会更新这部分缓存；提醒始终包含自定义课程。
            val today = LocalDate.now().toString()
            val refreshHidden = hidden && isOnline &&
                getCacheStore { Store.CacheStore.getConfiguration(customSyncKey, "") } != today
            val view = AggregationRepo.fetchAggregationMainPage(
                forceLoadFromCloud = refreshHidden, forceLoadFromLocal = !refreshHidden,
                showCustomCourse = true, showCustomThing = false, users = source.users,
            )
            if (refreshHidden) setCacheStore { Store.CacheStore.setConfiguration(customSyncKey, today) }
            view.todayViewList.map {
                it.generateKey()
                ReminderCourse(it.user.studentId, it.key, it.courseName, it.weekList, it.day,
                    it.startDayTime, it.endDayTime, it.startTime.format(Formatter.TIME_NO_SECONDS),
                    it.endTime.format(Formatter.TIME_NO_SECONDS), it.location)
            }
        } else emptyList()
        publicationMutex.withLock {
            // 将归属复核和发布放在同一临界区，避免撤销后的旧请求再次写入系统。
            val current = currentSource()
            check(current?.owner == owner && current.config == config) { "账号或学期已变化，请重试" }
            replace(reminderPlan(LocalDateTime.now(), source.time, config.start, courses, exams), owner)
        }
    }

    private suspend fun replace(plan: List<PlannedReminder>, owner: String) {
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            val previous = getCacheStore { Store.CacheStore.getConfiguration(OWNER_KEY, "") }
            // 系统可能只发布了部分提醒就中断。必须先保存归属，切换账号时才能撤销它们。
            if (plan.isNotEmpty() && previous != owner) {
                setCacheStore { Store.CacheStore.setConfiguration(OWNER_KEY, owner) }
            }
            ArkTsBridge.call("syncReminders", nativeJson.encodeToString(plan))
            if (plan.isEmpty() && previous.isNotEmpty()) {
                setCacheStore { Store.CacheStore.removeConfiguration(OWNER_KEY) }
            }
        }
    }

    private suspend fun examList(user: User, config: Settings, refresh: Boolean): List<ReminderExam> {
        val key = "harmonyReminderExams-" + "${user.studentId}:${config.year}:${config.term}".sha256()
        val stored = getCacheStore { Store.CacheStore.getConfiguration(key, "") }
        val cached = stored.takeIf { it.isNotEmpty() }?.let { runCatching { nativeJson.decodeFromString<ExamCache>(it) }.getOrNull() }
        val today = LocalDate.now()
        if (!refresh && cached?.fetched == today) return cached.items
        // 手动刷新失败后仍可使用旧内容，下次回到前台会重新获取最新考试安排。
        if (refresh && cached?.fetched == today) {
            setCacheStore { Store.CacheStore.setConfiguration(key, nativeJson.encodeToString(cached.copy(fetched = null))) }
        }
        val exams = mutableListOf<ReminderExam>()
        try {
            var index = 0
            do {
                val page = ExamRepo.getExamPage(user, config.year, config.term, index++, 50)
                exams.addAll(page.items.map { ReminderExam(it.date, it.courseName, it.time, it.location) })
                check(!page.hasNext || page.items.isNotEmpty()) { "考试分页数据不完整" }
            } while (page.hasNext)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (cached != null) {
                Logger.w("Exam reminder refresh failed, using cached exams")
                return cached.items
            }
            throw IllegalStateException("未能读取考试安排，请联网后重试", failure)
        }
        setCacheStore { Store.CacheStore.setConfiguration(key, nativeJson.encodeToString(ExamCache(today, exams))) }
        return exams
    }
}
