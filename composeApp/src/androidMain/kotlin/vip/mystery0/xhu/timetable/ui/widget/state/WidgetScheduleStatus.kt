package vip.mystery0.xhu.timetable.ui.widget.state

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import vip.mystery0.xhu.timetable.config.store.User

enum class WidgetScheduleStatus {
    Ready, LoggedOut, PendingSync;

    fun weekBadge(week: Int): String = when (this) {
        LoggedOut -> "未登录"
        PendingSync -> "待同步"
        Ready -> when {
            week <= 0 -> "未开学"
            week > 20 -> "已结课"
            else -> "第${week}周"
        }
    }

    val syncPrompt: String?
        get() = if (this == Ready) null else "打开西瓜课表同步课程"
}

/** 只把同一批账号的查询结果交给桌面；读取期间退出或切换账号时丢弃旧课表。 */
internal suspend fun <T> loadWidgetSchedule(
    logTag: String,
    selectedUsers: suspend () -> List<User>,
    safeState: (WidgetScheduleStatus) -> T,
    load: suspend (List<User>) -> T,
): T {
    val users = readScheduleData(logTag, selectedUsers) ?: return safeState(WidgetScheduleStatus.PendingSync)
    if (users.isEmpty()) return safeState(WidgetScheduleStatus.LoggedOut)
    val state = readScheduleData(logTag) { load(users) }
    val currentUsers = readScheduleData(logTag, selectedUsers) ?: return safeState(WidgetScheduleStatus.PendingSync)
    return when {
        currentUsers.isEmpty() -> safeState(WidgetScheduleStatus.LoggedOut)
        currentUsers.map { it.studentId }.toSet() != users.map { it.studentId }.toSet() ->
            safeState(WidgetScheduleStatus.PendingSync)
        else -> state ?: safeState(WidgetScheduleStatus.PendingSync)
    }
}

private suspend fun <T> readScheduleData(logTag: String, read: suspend () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Logger.w(tag = logTag) { "Widget schedule read failed (${e.javaClass.simpleName})" }
    null
}
