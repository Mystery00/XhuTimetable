package vip.mystery0.xhu.timetable.ui.screen

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.format
import vip.mystery0.xhu.timetable.config.store.Formatter
import vip.mystery0.xhu.timetable.model.response.Poems
import vip.mystery0.xhu.timetable.ui.theme.CourseColorHelper
import vip.mystery0.xhu.timetable.ui.theme.XhuColor
import vip.mystery0.xhu.timetable.ui.theme.XhuIcons
import vip.mystery0.xhu.timetable.utils.formatWithDecimal
import vip.mystery0.xhu.timetable.viewmodel.CourseStatus
import vip.mystery0.xhu.timetable.viewmodel.HolidayView
import vip.mystery0.xhu.timetable.viewmodel.TodayCourseSheet
import vip.mystery0.xhu.timetable.viewmodel.TodayThingSheet

private val dotSize = 9.dp
private val railWidth = 21.dp

@Composable
internal fun Modifier.classicTodayRail(alpha: Float): Modifier {
    val edge = MaterialTheme.colorScheme.surface.copy(alpha = 0.22f)
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f + 0.16f * alpha)
    return drawBehind {
        // 轴线与圆点共用中心点，并随主题和卡片不透明度调整对比度。
        val x = railWidth.toPx() / 2
        val from = Offset(x, 0f)
        val to = Offset(x, size.height)
        drawLine(edge, from, to, 2.dp.toPx())
        drawLine(line, from, to, 1.dp.toPx())
    }
}

@Composable
private fun ClassicTodayCard(
    alpha: Float,
    marker: Color,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(railWidth), contentAlignment = Alignment.Center) {
            Box(Modifier.size(dotSize).background(marker, CircleShape))
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = XhuColor.cardBackground.copy(alpha = alpha),
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        ) {
            val click = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
            Column(modifier = Modifier.fillMaxWidth().then(click), content = content)
        }
    }
}

@Composable
private fun Melon(color: Color) {
    Icon(XhuIcons.todayWaterMelon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
}

@Composable
internal fun ClassicCourseCard(
    alpha: Float,
    course: TodayCourseSheet,
    multiAccountMode: Boolean,
    showStatus: Boolean,
    onClick: (() -> Unit)?,
) {
    val accent = CourseColorHelper.accentText(course.color)
    ClassicTodayCard(alpha, accent, onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.widthIn(min = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Melon(accent)
                Text(course.timeText.first.format(Formatter.TIME_NO_SECONDS), style = MaterialTheme.typography.bodySmall)
                Text(course.timeText.second.format(Formatter.TIME_NO_SECONDS), style = MaterialTheme.typography.bodySmall)
            }
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent, RoundedCornerShape(4.dp)))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (multiAccountMode && course.accountTitle.isNotBlank()) {
                    Box(Modifier.align(Alignment.End)) { AccountBadge(course.accountTitle) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(course.courseName, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold,
                        fontSize = 16.sp, lineHeight = 20.sp)
                    Text(course.timeString, fontSize = 14.sp, lineHeight = 18.sp)
                }
                if (course.teacherName.isNotBlank()) Text(course.teacherName, style = MaterialTheme.typography.bodySmall)
                if (course.location.isNotBlank()) Text(course.location, style = MaterialTheme.typography.bodySmall)
                if (course.customTag.isNotBlank() || showStatus) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.weight(1f)) {
                            if (course.customTag.isNotBlank()) CourseSourceBadge(course.customTag)
                        }
                        if (showStatus) {
                            CourseStatusBadge(course.courseStatus,
                                if (course.courseStatus == CourseStatus.IN) "上课中" else course.courseStatus.title)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClassicThingCard(alpha: Float, thing: TodayThingSheet, multiAccountMode: Boolean) {
    val accent = CourseColorHelper.accentText(thing.color)
    var expanded by rememberSaveable(thing.title, thing.timeText, thing.remark) { mutableStateOf(false) }
    ClassicTodayCard(alpha, accent, onClick = if (thing.remark.isBlank()) null else { { expanded = !expanded } }) {
        if (multiAccountMode && thing.accountTitle.isNotBlank()) {
            Box(Modifier.align(Alignment.End).padding(top = 6.dp, end = 8.dp)) { AccountBadge(thing.accountTitle) }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Melon(accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(thing.title, color = accent, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                Text(thing.timeText, style = MaterialTheme.typography.bodySmall)
                if (thing.location.isNotBlank()) Text(thing.location, style = MaterialTheme.typography.bodySmall)
                if (thing.remark.isNotBlank()) {
                    Text(thing.remark, modifier = Modifier.animateContentSize(), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis)
                }
            }
            if (thing.saveAsCountDown) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (thing.remainDays <= 0L) {
                        Text("就在\n今天", color = accent, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                    } else {
                        val years = thing.remainDays > 730
                        Text("还剩", style = MaterialTheme.typography.labelSmall)
                        Text(if (years) (thing.remainDays / 365.0).formatWithDecimal(1) else thing.remainDays.toString(),
                            color = accent, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                        Text(if (years) "年" else "天", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClassicHolidayCard(alpha: Float, holiday: HolidayView) {
    val accent = CourseColorHelper.accentText(holiday.color)
    ClassicTodayCard(alpha, accent) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Melon(accent)
            Text(holiday.showTitle, color = accent, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
internal fun ClassicPoemsCard(alpha: Float, poems: Poems, onClick: () -> Unit) {
    ClassicTodayCard(alpha, MaterialTheme.colorScheme.tertiary, onClick) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(poems.content, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium)
            Text("——${poems.origin.author}《${poems.origin.title}》", modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
