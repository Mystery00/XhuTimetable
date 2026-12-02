package vip.mystery0.xhu.timetable.ui.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import vip.mystery0.xhu.timetable.ui.screen.calendarActions
import vip.mystery0.xhu.timetable.ui.screen.calendarContent
import vip.mystery0.xhu.timetable.ui.screen.calendarTitleBar
import vip.mystery0.xhu.timetable.ui.screen.profileCourseActions
import vip.mystery0.xhu.timetable.ui.screen.profileCourseContent
import vip.mystery0.xhu.timetable.ui.screen.profileCourseTitleBar
import vip.mystery0.xhu.timetable.ui.screen.todayCourseActions
import vip.mystery0.xhu.timetable.ui.screen.todayCourseContent
import vip.mystery0.xhu.timetable.ui.screen.todayCourseTitleBar
import vip.mystery0.xhu.timetable.ui.screen.weekCourseActions
import vip.mystery0.xhu.timetable.ui.screen.weekCourseContent
import vip.mystery0.xhu.timetable.ui.screen.weekCourseTitleBar
import vip.mystery0.xhu.timetable.ui.theme.XhuStateIcons

internal enum class Tab(
    val label: String,
    val otherLabel: String = label,
    val icon: Pair<Pair<DrawableResource, DrawableResource>, Pair<DrawableResource, DrawableResource>>,
    val titleBar: TabTitle? = null,
    val actions: TabAction? = null,
    val content: TabContent,
    val useBackgroundImage: Boolean = true,
) {
    TODAY(
        label = "今日",
        otherLabel = "明日",
        icon = XhuStateIcons.todayCourse,
        titleBar = todayCourseTitleBar,
        actions = todayCourseActions,
        content = todayCourseContent,
        useBackgroundImage = true,
    ),
    WEEK(
        label = "本周",
        icon = XhuStateIcons.weekCourse,
        titleBar = weekCourseTitleBar,
        actions = weekCourseActions,
        content = weekCourseContent,
        useBackgroundImage = true,
    ),
    CALENDAR(
        label = "月历",
        icon = XhuStateIcons.calendar,
        titleBar = calendarTitleBar,
        actions = calendarActions,
        content = calendarContent,
        useBackgroundImage = true,
    ),
    PROFILE(
        label = "我的",
        icon = XhuStateIcons.profile,
        titleBar = profileCourseTitleBar,
        actions = profileCourseActions,
        content = profileCourseContent,
        useBackgroundImage = false,
    ),
}

internal fun tabOfWhenEnableCalendar(index: Int): Tab = when (index) {
    0 -> Tab.TODAY
    1 -> Tab.WEEK
    2 -> Tab.CALENDAR
    3 -> Tab.PROFILE
    else -> Tab.PROFILE
}

internal fun tabOfWhenDisableCalendar(index: Int): Tab = when (index) {
    0 -> Tab.TODAY
    1 -> Tab.WEEK
    2 -> Tab.PROFILE
    else -> Tab.PROFILE
}

typealias TabTitle = @Composable () -> Unit
typealias TabAction = @Composable RowScope.() -> Boolean
typealias TabContent = @Composable ColumnScope.() -> Unit

/**
 * 悬浮底栏模式下，提供给各一级 Tab 页的底部安全留白高度（包含导航栏手势区 + 悬浮胶囊高度），
 * 以便滚动内容能够穿透到底栏背后，同时滚动到底部时最后一项不被底栏遮挡。
 */
val LocalMainBottomBarInset = compositionLocalOf { 0.dp }
