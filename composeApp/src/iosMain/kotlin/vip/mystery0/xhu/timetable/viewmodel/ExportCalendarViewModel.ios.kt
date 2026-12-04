package vip.mystery0.xhu.timetable.viewmodel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.koin.core.component.inject
import vip.mystery0.xhu.timetable.api.CalendarApi
import vip.mystery0.xhu.timetable.base.BaseDataRepo
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.base.UserSelectDataLoader
import vip.mystery0.xhu.timetable.base.appName
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.networkErrorHandler
import vip.mystery0.xhu.timetable.config.store.UserStore.withAutoLoginOnce
import vip.mystery0.xhu.timetable.config.store.getConfigStore
import vip.mystery0.xhu.timetable.model.CalendarAccount
import vip.mystery0.xhu.timetable.module.desc
import vip.mystery0.xhu.timetable.repository.IosCalendarBridgeRegistry
import vip.mystery0.xhu.timetable.repository.IosCalendarEventPayload
import vip.mystery0.xhu.timetable.ui.theme.ColorPool

enum class IosCalendarPermission {
    NOT_DETERMINED,
    GRANTED,
    DENIED,
}

data class IosCalendarAccountUi(
    val calendarId: String,
    val accountName: String,
    val displayName: String,
    val studentId: String,
    val studentName: String,
    val eventCount: Int,
    val color: Color,
)

data class IosCalendarListState(
    val loading: Boolean = false,
    val list: List<IosCalendarAccountUi> = emptyList(),
    val errorMessage: String = "",
)

data class IosCalendarActionState(
    val loading: Boolean = false,
    val loadingText: String = "",
    val successMessage: String = "",
    val errorMessage: String = "",
)

class IosExportCalendarViewModel : ComposeViewModel(), BaseDataRepo {
    private val calendarApi: CalendarApi by inject()
    val userSelect = UserSelectDataLoader()

    private val _permission = MutableStateFlow(IosCalendarPermission.NOT_DETERMINED)
    val permission: StateFlow<IosCalendarPermission> = _permission

    private val _listState = MutableStateFlow(IosCalendarListState())
    val listState: StateFlow<IosCalendarListState> = _listState

    private val _actionState = MutableStateFlow(IosCalendarActionState())
    val actionState: StateFlow<IosCalendarActionState> = _actionState

    fun init() {
        viewModelScope.safeLaunch {
            userSelect.init()
            refreshPermissionAndLoad()
        }
    }

    fun refreshPermissionAndLoad() {
        val status = IosCalendarBridgeRegistry.bridge?.permissionStatus() ?: 2
        val mapped = when (status) {
            1 -> IosCalendarPermission.GRANTED
            0 -> IosCalendarPermission.NOT_DETERMINED
            else -> IosCalendarPermission.DENIED
        }
        _permission.value = mapped
        if (mapped == IosCalendarPermission.GRANTED) {
            loadCalendarList()
        }
    }

    fun requestPermissionOrOpenSettings() {
        val bridge = IosCalendarBridgeRegistry.bridge ?: return
        when (_permission.value) {
            IosCalendarPermission.NOT_DETERMINED -> {
                bridge.requestPermission { granted ->
                    _permission.value = if (granted) {
                        IosCalendarPermission.GRANTED
                    } else {
                        IosCalendarPermission.DENIED
                    }
                    if (granted) {
                        loadCalendarList()
                    }
                }
            }

            IosCalendarPermission.DENIED -> {
                bridge.openAppSettings()
            }

            IosCalendarPermission.GRANTED -> {
                loadCalendarList()
            }
        }
    }

    fun loadCalendarList() {
        val bridge = IosCalendarBridgeRegistry.bridge ?: return
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("load iOS calendar list failed", throwable)
            _listState.value = IosCalendarListState(errorMessage = throwable.desc())
        }) {
            _listState.value = _listState.value.copy(loading = true, errorMessage = "")
            val items = withContext(Dispatchers.IO) {
                bridge.listCalendars(appName()).map { item ->
                    IosCalendarAccountUi(
                        calendarId = item.calendarId,
                        accountName = item.accountName,
                        displayName = item.displayName,
                        studentId = item.studentId,
                        studentName = item.studentName,
                        eventCount = item.eventCount,
                        color = Color(item.colorArgb),
                    )
                }
            }
            _listState.value = IosCalendarListState(list = items)
        }
    }

    suspend fun findExistingCalendarTitle(): String? {
        val bridge = IosCalendarBridgeRegistry.bridge ?: return null
        val selectedUser = userSelect.getSelectedUser() ?: return null
        val account = CalendarAccount.byAccount(selectedUser.studentId, selectedUser.info.name)
        val accountName = account.generateAccountName()
        val displayName = account.displayName
        return runCatching {
            withContext(Dispatchers.IO) {
                bridge.findExistingCalendarTitle(
                    accountName = accountName,
                    displayName = displayName,
                )
            }
        }.onFailure { throwable ->
            logger.w("check existing iOS calendar failed", throwable)
        }.getOrNull()
    }

    fun exportCalendar(
        includeCustomCourse: Boolean,
        includeCustomThing: Boolean,
        reminderList: List<Int>,
    ) {
        val bridge = IosCalendarBridgeRegistry.bridge ?: run {
            _actionState.value = IosCalendarActionState(errorMessage = "系统日历桥接未初始化")
            return
        }
        if (_actionState.value.loading) return

        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("export iOS calendar failed", throwable)
            _actionState.value = IosCalendarActionState(errorMessage = throwable.desc())
        }) {
            _actionState.value = IosCalendarActionState(
                loading = true,
                loadingText = "正在拉取课程并写入系统日历…",
            )
            val selectedUser = userSelect.getSelectedUser()
            if (selectedUser == null) {
                _actionState.value = IosCalendarActionState(errorMessage = "选择用户为空，请重新选择")
                return@safeLaunch
            }
            checkForceLoadFromCloud(true)
            val year = getConfigStore { nowYear }
            val term = getConfigStore { nowTerm }
            val responseList = selectedUser.withAutoLoginOnce { token ->
                calendarApi.exportCalendarEventList(
                    token = token,
                    year = year,
                    term = term,
                    includeCustomCourse = includeCustomCourse,
                    includeCustomThing = includeCustomThing,
                )
            }
            val account = CalendarAccount.byAccount(selectedUser.studentId, selectedUser.info.name)
            val accountName = account.generateAccountName()
            val displayName = account.displayName
            val colorArgb = ColorPool.random.toArgb()
            val payloads = withContext(Dispatchers.Default) {
                responseList.map { resp ->
                    val notes = buildString {
                        if (resp.description.isNotBlank()) {
                            append(resp.description)
                        }
                        if (resp.attenders.isNotEmpty()) {
                            if (isNotEmpty()) append("\n")
                            append("相关人员：")
                            append(resp.attenders.joinToString("、"))
                        }
                    }
                    IosCalendarEventPayload(
                        title = resp.title,
                        startMillis = resp.startTime.toEpochMilliseconds(),
                        endMillis = resp.endTime.toEpochMilliseconds(),
                        location = resp.location,
                        notes = notes,
                        allDay = resp.allDay,
                        reminderMinutes = reminderList.toList(),
                    )
                }
            }
            val errorMsg = withContext(Dispatchers.IO) {
                bridge.exportEvents(
                    appName = appName(),
                    accountName = accountName,
                    displayName = displayName,
                    studentId = selectedUser.studentId,
                    studentName = selectedUser.info.name,
                    colorArgb = colorArgb,
                    events = payloads,
                )
            }
            if (!errorMsg.isNullOrBlank()) {
                _actionState.value = IosCalendarActionState(errorMessage = errorMsg)
                return@safeLaunch
            }
            _actionState.value = IosCalendarActionState(
                successMessage = "已导出 ${payloads.size} 个日程到系统日历",
            )
            loadCalendarList()
        }
    }

    fun deleteCalendar(calendarId: String) {
        val bridge = IosCalendarBridgeRegistry.bridge ?: return
        if (_actionState.value.loading) return

        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("delete iOS calendar failed", throwable)
            _actionState.value = IosCalendarActionState(errorMessage = throwable.desc())
        }) {
            _actionState.value = IosCalendarActionState(
                loading = true,
                loadingText = "正在删除导出日历…",
            )
            val errorMsg = withContext(Dispatchers.IO) {
                bridge.deleteCalendar(calendarId)
            }
            if (!errorMsg.isNullOrBlank()) {
                _actionState.value = IosCalendarActionState(errorMessage = errorMsg)
                return@safeLaunch
            }
            _actionState.value = IosCalendarActionState(successMessage = "已删除导出日历")
            loadCalendarList()
        }
    }

    fun selectUser(studentId: String) {
        viewModelScope.safeLaunch {
            userSelect.setSelected(studentId)
        }
    }

    fun clearActionMessages() {
        _actionState.value = _actionState.value.copy(
            successMessage = "",
            errorMessage = "",
        )
    }

    fun clearListError() {
        _listState.value = _listState.value.copy(errorMessage = "")
    }
}
