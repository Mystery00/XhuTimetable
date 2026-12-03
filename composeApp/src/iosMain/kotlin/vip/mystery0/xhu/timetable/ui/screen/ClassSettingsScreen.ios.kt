package vip.mystery0.xhu.timetable.ui.screen

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import vip.mystery0.xhu.timetable.ui.component.preference.XhuSettingsMenuLink
import vip.mystery0.xhu.timetable.ui.navigation.LocalNavController
import vip.mystery0.xhu.timetable.ui.navigation.RouteExportCalendar
import vip.mystery0.xhu.timetable.ui.navigation.navigateAndSave
import vip.mystery0.xhu.timetable.ui.theme.XhuIcons

@Composable
actual fun ExportToCalendarSettings() {
    val navController = LocalNavController.current
    XhuSettingsMenuLink(
        icon = {
            Icon(
                painter = XhuIcons.exportCalendar,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        },
        title = { Text(text = "导出到日历") },
        onClick = {
            navController.navigateAndSave(RouteExportCalendar)
        }
    )
}
