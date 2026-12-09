package vip.mystery0.xhu.timetable.ui.widget.state

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.glance.state.GlanceStateDefinition
import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.datetime.toJavaLocalDate
import vip.mystery0.xhu.timetable.config.store.User
import vip.mystery0.xhu.timetable.ui.widget.widgetDataStoreFile
import vip.mystery0.xhu.timetable.utils.asLocalDateTime
import vip.mystery0.xhu.timetable.widget.WidgetSnapshot
import vip.mystery0.xhu.timetable.widget.WidgetSnapshotRepo
import java.io.File
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

class TodayGlanceStateDefinition : GlanceStateDefinition<TodayCourseStateGlance> {
    override suspend fun getDataStore(
        context: Context,
        fileKey: String
    ): DataStore<TodayCourseStateGlance> = TodayCourseDataStore()

    override fun getLocation(context: Context, fileKey: String): File =
        context.widgetDataStoreFile(fileKey)
}

class TodayCourseDataStore : DataStore<TodayCourseStateGlance> {
    override val data: Flow<TodayCourseStateGlance> = flow {
        val state = loadTodayGlanceState(
            Clock.System.now(),
            WidgetSnapshotRepo::selectedUsers,
            WidgetSnapshotRepo::generate,
        )
        emit(state)
    }.flowOn(Dispatchers.Default)

    override suspend fun updateData(transform: suspend (t: TodayCourseStateGlance) -> TodayCourseStateGlance): TodayCourseStateGlance =
        TodayCourseStateGlance.empty(Clock.System.now(), WidgetScheduleStatus.PendingSync)
}

internal suspend fun loadTodayGlanceState(
    now: Instant,
    selectedUsers: suspend () -> List<User>,
    loadSnapshot: suspend (List<User>) -> WidgetSnapshot,
): TodayCourseStateGlance {
    val date = now.asLocalDateTime().date.toJavaLocalDate()
    val nowMillis = now.toEpochMilliseconds()
    return loadWidgetSchedule("TodayWidget", selectedUsers, { TodayCourseStateGlance.empty(now, it) }) { users ->
        val snapshot = loadSnapshot(users)
        if (snapshot.state == "loggedOut") {
            return@loadWidgetSchedule TodayCourseStateGlance.empty(now, WidgetScheduleStatus.LoggedOut)
        }
        val day = snapshot.days.firstOrNull { it.date == date.toString() }
        if (snapshot.state != "ready" || day == null || nowMillis >= snapshot.validUntilMillis) {
            Logger.w(tag = "TodayWidget") { "No valid widget snapshot for the current date" }
            return@loadWidgetSchedule TodayCourseStateGlance.empty(now, WidgetScheduleStatus.PendingSync)
        }
        val items = day.items.mapIndexed { index, item ->
            CourseGlance(
                courseId = index.toLong(),
                courseName = item.title,
                location = item.location,
                time = item.timeText,
                color = Color(item.colorArgb.toInt()),
                startMillis = item.startMillis,
                endMillis = item.endMillis,
                isThing = item.kind == "thing",
            )
        }
        TodayCourseStateGlance(date, day.week, items, WidgetScheduleStatus.Ready, nowMillis)
    }
}

data class TodayCourseStateGlance(
    val date: LocalDate,
    val currentWeek: Int,
    val todayCourseList: List<CourseGlance>,
    val status: WidgetScheduleStatus,
    val nowMillis: Long,
) {
    val hasCourseToday: Boolean
        get() = todayCourseList.any { !it.isThing }

    val remainingItems: List<CourseGlance>
        get() = todayCourseList.filter { it.isThing || it.endMillis > nowMillis }

    val nextCourse: CourseGlance?
        get() = todayCourseList.firstOrNull { !it.isThing && it.endMillis > nowMillis }

    val dateLabel: String
        get() {
            val weekName = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINESE)
            return "${date.monthValue}月${date.dayOfMonth}日 $weekName"
        }

    val isLoggedOut: Boolean
        get() = status == WidgetScheduleStatus.LoggedOut

    val weekBadgeText: String
        get() = status.weekBadge(currentWeek)

    val syncPrompt: String?
        get() = status.syncPrompt

    companion object {
        internal fun empty(now: Instant, status: WidgetScheduleStatus) = TodayCourseStateGlance(
            date = now.asLocalDateTime().date.toJavaLocalDate(),
            currentWeek = 0,
            todayCourseList = emptyList(),
            status = status,
            nowMillis = now.toEpochMilliseconds(),
        )
    }
}

data class CourseGlance(
    val courseId: Long,
    val courseName: String,
    val location: String,
    val time: String,
    val color: Color,
    val startMillis: Long = 0L,
    val endMillis: Long = 0L,
    val isThing: Boolean = false,
) {
    fun isOngoing(nowMillis: Long): Boolean = !isThing && startMillis in 1..nowMillis && endMillis > nowMillis
}
