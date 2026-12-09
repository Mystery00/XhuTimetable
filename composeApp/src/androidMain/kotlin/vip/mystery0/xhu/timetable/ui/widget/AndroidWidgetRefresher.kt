package vip.mystery0.xhu.timetable.ui.widget

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import vip.mystery0.xhu.timetable.config.store.EventBus
import vip.mystery0.xhu.timetable.config.store.SingleEvent
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.widget.WidgetRefreshSignal

internal object AndroidWidgetRefresher {
    private val providers: Map<Class<out GlanceAppWidget>, () -> GlanceAppWidget> = mapOf(
        TodayGlanceAppWidget::class.java to ::TodayGlanceAppWidget,
        NextCourseGlanceAppWidget::class.java to ::NextCourseGlanceAppWidget,
        WeekGlanceAppWidget::class.java to ::WeekGlanceAppWidget,
    )

    private val widgetEvents = setOf(
        EventType.USER_LIST_CHANGED, EventType.CHANGE_MAIN_USER, EventType.MAIN_USER_LOGOUT,
        EventType.MULTI_MODE_CHANGED, EventType.CHANGE_CURRENT_YEAR_AND_TERM, EventType.CHANGE_TERM_START_TIME,
        EventType.CHANGE_SHOW_CUSTOM_COURSE, EventType.CHANGE_SHOW_CUSTOM_THING, EventType.CHANGE_COURSE_COLOR,
        EventType.CHANGE_CUSTOM_ACCOUNT_TITLE, EventType.CHANGE_CUSTOM_UI, EventType.CHANGE_SHOW_NOT_THIS_WEEK,
        EventType.CHANGE_SHOW_STATUS, EventType.CHANGE_AUTO_SHOW_TOMORROW_COURSE, EventType.CHANGE_SHOW_HOLIDAY,
        EventType.CHANGE_CAMPUS,
    )

    fun start(application: Application) {
        val processName = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Application.getProcessName()
            } else {
                application.getSystemService(ActivityManager::class.java)?.runningAppProcesses
                    ?.firstOrNull { it.pid == Process.myPid() }?.processName
            }
        } catch (e: RuntimeException) {
            Logger.w("Cannot identify widget refresh process", e)
            return
        }
        if (processName == null || processName != application.applicationInfo.processName) return

        CoroutineScope(Dispatchers.Default).launch {
            requests(WidgetRefreshSignal.changes, EventBus.flow).collect { updateInstalled(application) }
        }
    }

    @OptIn(FlowPreview::class)
    internal fun requests(changes: Flow<WidgetRefreshSignal.Request>, events: Flow<SingleEvent<EventType>>): Flow<Unit> =
        merge(
            changes.drop(1).map { Unit },
            events.filter { it.peekContent() in widgetEvents }.map { Unit },
        ).debounce(200).conflate()

    private suspend fun updateInstalled(context: Context) {
        updateInstalled(
            isInstalled = { GlanceAppWidgetManager(context).getGlanceIds(it).isNotEmpty() },
            update = { providers.getValue(it)().updateAll(context) },
        )
    }

    internal suspend fun updateInstalled(
        isInstalled: suspend (Class<out GlanceAppWidget>) -> Boolean,
        update: suspend (Class<out GlanceAppWidget>) -> Unit,
    ) {
        for (widget in providers.keys) {
            try {
                if (isInstalled(widget)) update(widget)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w("Failed to refresh ${widget.simpleName}", e)
            }
        }
    }
}
