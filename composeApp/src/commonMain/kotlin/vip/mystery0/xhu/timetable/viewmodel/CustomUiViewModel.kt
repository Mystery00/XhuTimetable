package vip.mystery0.xhu.timetable.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.store.EventBus
import vip.mystery0.xhu.timetable.config.store.GlobalConfigStore
import vip.mystery0.xhu.timetable.config.store.getConfigStore
import vip.mystery0.xhu.timetable.config.store.setConfigStore
import vip.mystery0.xhu.timetable.model.CustomUi
import vip.mystery0.xhu.timetable.model.WeekCourseView
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.repository.local.AggregationLocalRepo
import vip.mystery0.xhu.timetable.utils.now

class CustomUiViewModel : ComposeViewModel() {
    private val _randomWeekCourse = MutableStateFlow<List<WeekCourseView>>(emptyList())
    val randomWeekCourse: StateFlow<List<WeekCourseView>> = _randomWeekCourse

    private val _randomTodayCourse = MutableStateFlow<List<TodayCourseSheet>>(emptyList())
    val randomTodayCourse: StateFlow<List<TodayCourseSheet>> = _randomTodayCourse

    private val _customUi = MutableStateFlow(GlobalConfigStore.customUi)
    val customUi: StateFlow<CustomUi> = _customUi
    private val _savedUi = MutableStateFlow(_customUi.value)
    val savedUi: StateFlow<CustomUi> = _savedUi

    val todayCourseStyle = MutableStateFlow(_customUi.value.todayCourseStyle)
    val showTodayWeekStrip = MutableStateFlow(_customUi.value.showTodayWeekStrip)
    val weekItemHeight = MutableStateFlow(_customUi.value.weekItemHeight)
    val todayBackgroundAlpha = MutableStateFlow(_customUi.value.todayBackgroundAlpha)
    val weekBackgroundAlpha = MutableStateFlow(_customUi.value.weekBackgroundAlpha)
    val weekItemCorner = MutableStateFlow(_customUi.value.weekItemCorner)
    val weekTitleTemplate = MutableStateFlow(_customUi.value.weekTitleTemplate)
    val weekNotTitleTemplate = MutableStateFlow(_customUi.value.weekNotTitleTemplate)
    val weekTitleTextSize = MutableStateFlow(_customUi.value.weekTitleTextSize)
    val backgroundImageBlur = MutableStateFlow(_customUi.value.backgroundImageBlur)

    fun init() {
        // 同一导航条目重建界面时保留草稿，只刷新用于预览的课程。
        refreshRandomCourse()
    }

    private suspend fun loadCustomUi() {
        val customUi = getConfigStore { customUi }
        _savedUi.value = customUi
        _customUi.value = customUi
        weekItemHeight.value = customUi.weekItemHeight
        todayBackgroundAlpha.value = customUi.todayBackgroundAlpha
        weekBackgroundAlpha.value = customUi.weekBackgroundAlpha
        weekItemCorner.value = customUi.weekItemCorner
        weekTitleTemplate.value = customUi.weekTitleTemplate
        weekNotTitleTemplate.value = customUi.weekNotTitleTemplate
        weekTitleTextSize.value = customUi.weekTitleTextSize
        backgroundImageBlur.value = customUi.backgroundImageBlur
        todayCourseStyle.value = customUi.todayCourseStyle
        showTodayWeekStrip.value = customUi.showTodayWeekStrip
    }

    fun refreshRandomCourse() {
        viewModelScope.safeLaunch {
            val (weekList, todayList) = AggregationLocalRepo.getRandomCourseList(
                weekSize = 6,
                todaySize = 2
            )
            val today = LocalDate.now()
            val now = LocalDateTime.now()
            _randomWeekCourse.value = weekList
            _randomTodayCourse.value = todayList.map {
                it.updateTime()
                TodayCourseSheet(
                    it.courseName,
                    it.teacher,
                    (it.startDayTime..it.endDayTime).sorted().toMutableSet(),
                    it.startTime to it.endTime,
                    it.courseDayTime,
                    it.location,
                    it.backgroundColor,
                    today,
                    "",
                ).calc(now)
            }
        }
    }

    suspend fun reset() = persist(CustomUi.DEFAULT)

    private fun draft() = CustomUi(
        todayBackgroundAlpha = todayBackgroundAlpha.value,
        weekItemHeight = weekItemHeight.value,
        weekBackgroundAlpha = weekBackgroundAlpha.value,
        weekItemCorner = weekItemCorner.value,
        weekTitleTemplate = weekTitleTemplate.value.ifEmpty { CustomUi.DEFAULT.weekTitleTemplate },
        weekNotTitleTemplate = weekNotTitleTemplate.value.ifEmpty { CustomUi.DEFAULT.weekNotTitleTemplate },
        weekTitleTextSize = weekTitleTextSize.value,
        backgroundImageBlur = backgroundImageBlur.value,
        todayCourseStyle = todayCourseStyle.value,
        showTodayWeekStrip = showTodayWeekStrip.value,
    )

    fun update() {
        _customUi.value = draft()
    }

    suspend fun save() = persist(draft())

    private suspend fun persist(value: CustomUi) {
        setConfigStore { customUi = value }
        EventBus.post(EventType.CHANGE_CUSTOM_UI)
        EventBus.post(EventType.CHANGE_MAIN_BACKGROUND)
        loadCustomUi()
    }
}
