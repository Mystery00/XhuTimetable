package vip.mystery0.xhu.timetable.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import vip.mystery0.xhu.timetable.base.ComposeViewModel

class PagerMainViewModel : ComposeViewModel() {
    val showPracticalCourseSheet = MutableStateFlow(false)

    // 纯 UI 层跨平台弹窗/Sheet 控制状态
    val showAddSheet = MutableStateFlow(false)
    val showWeekPickerSheet = MutableStateFlow(false)
    val calendarDisplayTitle = MutableStateFlow<String?>(null)
}
