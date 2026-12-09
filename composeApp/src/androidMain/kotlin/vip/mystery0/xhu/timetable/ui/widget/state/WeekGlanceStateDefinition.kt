package vip.mystery0.xhu.timetable.ui.widget.state

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.glance.state.GlanceStateDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.datetime.toJavaLocalDate
import vip.mystery0.xhu.timetable.config.store.User
import vip.mystery0.xhu.timetable.model.WidgetWeekItem
import vip.mystery0.xhu.timetable.repository.WidgetRepo
import vip.mystery0.xhu.timetable.ui.widget.widgetDataStoreFile
import vip.mystery0.xhu.timetable.utils.asLocalDateTime
import vip.mystery0.xhu.timetable.widget.WidgetSnapshotRepo
import java.io.File
import java.time.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

class WeekGlanceStateDefinition : GlanceStateDefinition<WeekCourseStateGlance> {
    override suspend fun getDataStore(
        context: Context,
        fileKey: String
    ): DataStore<WeekCourseStateGlance> = WeekCourseDataStore()

    override fun getLocation(context: Context, fileKey: String): File =
        context.widgetDataStoreFile(fileKey)
}

class WeekCourseDataStore : DataStore<WeekCourseStateGlance> {
    override val data: Flow<WeekCourseStateGlance> = flow {
        val state = loadWeekGlanceState(
            Clock.System.now(),
            WidgetSnapshotRepo::selectedUsers,
            WidgetRepo::calculateWeek,
            WidgetRepo::getWeekList,
        )
        emit(state)
    }.flowOn(Dispatchers.Default)

    override suspend fun updateData(transform: suspend (t: WeekCourseStateGlance) -> WeekCourseStateGlance): WeekCourseStateGlance =
        WeekCourseStateGlance(Clock.System.now().asLocalDateTime().date.toJavaLocalDate(), status = WidgetScheduleStatus.PendingSync)
}

internal suspend fun loadWeekGlanceState(
    now: Instant,
    selectedUsers: suspend () -> List<User>,
    calculateWeek: suspend (kotlinx.datetime.LocalDate) -> Int,
    loadCourses: suspend (Int, List<User>) -> List<List<WidgetWeekItem>>,
): WeekCourseStateGlance {
    val date = now.asLocalDateTime().date
    val displayDate = date.toJavaLocalDate()
    return loadWidgetSchedule("WeekWidget", selectedUsers, { WeekCourseStateGlance(displayDate, status = it) }) { users ->
        val week = calculateWeek(date)
        WeekCourseStateGlance(displayDate, week, loadCourses(week, users), WidgetScheduleStatus.Ready)
    }
}

data class WeekCourseStateGlance(
    val date: LocalDate,
    val currentWeek: Int = 0,
    val weekCourseList: List<List<WidgetWeekItem>> = emptyList(),
    val status: WidgetScheduleStatus,
) {
    val startDate: LocalDate
        get() = date.minusDays(date.dayOfWeek.value - 1L)

    val hasData: Boolean
        get() = weekCourseList.isNotEmpty()

    val isLoggedOut: Boolean
        get() = status == WidgetScheduleStatus.LoggedOut

    val weekBadgeText: String
        get() = status.weekBadge(currentWeek)

    val syncPrompt: String?
        get() = status.syncPrompt
}
