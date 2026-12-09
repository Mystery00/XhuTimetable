package vip.mystery0.xhu.timetable.widget

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import vip.mystery0.xhu.timetable.config.store.SingleEvent
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.ui.widget.AndroidWidgetRefresher
import vip.mystery0.xhu.timetable.ui.widget.NextCourseGlanceAppWidget
import vip.mystery0.xhu.timetable.ui.widget.TodayGlanceAppWidget
import vip.mystery0.xhu.timetable.ui.widget.WeekGlanceAppWidget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AndroidWidgetRefresherTest {
    @Test
    fun missingOrFailingProvidersDoNotPreventOtherInstalledWidgetsFromUpdating() = runBlocking {
        val writers = Logger.config.logWriterList
        Logger.setLogWriters(emptyList())
        try {
            val updated = mutableListOf<String>()
            AndroidWidgetRefresher.updateInstalled(
                isInstalled = { it != NextCourseGlanceAppWidget::class.java },
                update = { widget ->
                    if (widget == TodayGlanceAppWidget::class.java) error("launcher unavailable")
                    updated += widget.simpleName
                },
            )
            assertEquals(listOf(WeekGlanceAppWidget::class.java.simpleName), updated)
            assertFailsWith<CancellationException> {
                AndroidWidgetRefresher.updateInstalled({ throw CancellationException() }, { error("unexpected update") })
            }
        } finally {
            Logger.setLogWriters(writers)
        }
        Unit
    }

    @Test
    fun initialRevisionAndUnrelatedEventsDoNotRefresh() = runBlocking {
        val refreshes = AndroidWidgetRefresher.requests(
            flowOf(WidgetRefreshSignal.Request(8)),
            flowOf(SingleEvent(EventType.UPDATE_FEEDBACK_CHECK)),
        )
        assertTrue(refreshes.toList().isEmpty())
    }

    @Test
    fun changesAreCoalescedWithoutConsumingEvents() = runBlocking {
        val event = SingleEvent(EventType.CHANGE_TERM_START_TIME)
        val refreshes = AndroidWidgetRefresher.requests(
            flowOf(WidgetRefreshSignal.Request(8), WidgetRefreshSignal.Request(9)),
            flowOf(event, SingleEvent(EventType.CHANGE_COURSE_COLOR)),
        )
        assertEquals(listOf(Unit), refreshes.toList())
        assertEquals(EventType.CHANGE_TERM_START_TIME, event.getContentIfNotHandled())
        assertEquals(listOf(Unit), AndroidWidgetRefresher.requests(
            emptyFlow(), flowOf(SingleEvent(EventType.MAIN_USER_LOGOUT)),
        ).toList())
        assertEquals(listOf(Unit), AndroidWidgetRefresher.requests(
            flowOf(WidgetRefreshSignal.Request(0), WidgetRefreshSignal.Request(1)), emptyFlow(),
        ).toList())
    }
}
