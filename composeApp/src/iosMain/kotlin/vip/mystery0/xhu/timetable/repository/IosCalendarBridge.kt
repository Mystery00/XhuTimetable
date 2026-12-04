package vip.mystery0.xhu.timetable.repository

data class IosCalendarAccountItem(
    val calendarId: String,
    val accountName: String,
    val displayName: String,
    val studentId: String,
    val studentName: String,
    val eventCount: Int,
    val colorArgb: Int,
)

data class IosCalendarEventPayload(
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val location: String,
    val notes: String,
    val allDay: Boolean,
    val reminderMinutes: List<Int>,
)

interface IosCalendarBridge {
    /** 0 = 未决定, 1 = 已授权完全访问, 2 = 已拒绝或仅限写入 */
    fun permissionStatus(): Int

    fun requestPermission(onResult: (Boolean) -> Unit)

    fun openAppSettings()

    fun listCalendars(appName: String): List<IosCalendarAccountItem>

    /** 检测系统日历中是否已存在同账号或同名的日历；存在则返回其名称，否则返回 null */
    fun findExistingCalendarTitle(accountName: String, displayName: String): String?

    /** 返回错误信息；成功返回 null */
    fun exportEvents(
        appName: String,
        accountName: String,
        displayName: String,
        studentId: String,
        studentName: String,
        colorArgb: Int,
        events: List<IosCalendarEventPayload>,
    ): String?

    /** 返回错误信息；成功返回 null */
    fun deleteCalendar(calendarId: String): String?
}

object IosCalendarBridgeRegistry {
    var bridge: IosCalendarBridge? = null
}
