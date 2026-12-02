package vip.mystery0.xhu.timetable.viewmodel

import androidx.lifecycle.viewModelScope
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.format
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.base.TermSelectDataLoader
import vip.mystery0.xhu.timetable.base.UserSelectDataLoader
import vip.mystery0.xhu.timetable.base.YearSelectDataLoader
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.networkErrorHandler
import vip.mystery0.xhu.timetable.model.response.ScoreGpaResponse
import vip.mystery0.xhu.timetable.model.response.ScoreResponse
import vip.mystery0.xhu.timetable.module.desc
import vip.mystery0.xhu.timetable.push.PushPermissionState
import vip.mystery0.xhu.timetable.push.pushManager
import vip.mystery0.xhu.timetable.repository.JobRepo
import vip.mystery0.xhu.timetable.repository.ScoreRepo
import vip.mystery0.xhu.timetable.utils.asLocalDateTime
import vip.mystery0.xhu.timetable.utils.chinaDateTimeNoSeconds
import vip.mystery0.xhu.timetable.utils.dateFormatter

enum class ScoreSortMode(
    val label: String,
) {
    DEFAULT("默认排序"),
    SCORE_DESC("分数降序"),
    SCORE_ASC("分数升序"),
    ;

    fun next(): ScoreSortMode = when (this) {
        DEFAULT -> SCORE_DESC
        SCORE_DESC -> SCORE_ASC
        SCORE_ASC -> DEFAULT
    }
}

data class ScoreDisplayItem(
    val originalIndex: Int,
    val score: ScoreResponse,
)

fun sortScoreItems(
    items: List<ScoreDisplayItem>,
    mode: ScoreSortMode,
): List<ScoreDisplayItem> = when (mode) {
    ScoreSortMode.DEFAULT -> items.sortedBy { it.originalIndex }
    ScoreSortMode.SCORE_DESC -> items.sortedWith(
        compareByDescending<ScoreDisplayItem> { it.score.score }
            .thenBy { it.originalIndex }
    )

    ScoreSortMode.SCORE_ASC -> items.sortedWith(
        compareBy<ScoreDisplayItem> { it.score.score }
            .thenBy { it.originalIndex }
    )
}

class ScoreViewModel : ComposeViewModel() {
    val userSelect = UserSelectDataLoader()
    val yearSelect = YearSelectDataLoader()
    val termSelect = TermSelectDataLoader()

    private val _rawScoreList = MutableStateFlow<List<ScoreDisplayItem>>(emptyList())

    private val _sortMode = MutableStateFlow(ScoreSortMode.DEFAULT)
    val sortMode: StateFlow<ScoreSortMode> = _sortMode

    private val _scoreList = MutableStateFlow<List<ScoreDisplayItem>>(emptyList())
    val scoreList: StateFlow<List<ScoreDisplayItem>> = _scoreList

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    private val _loadingErrorMessage = MutableStateFlow<String?>(null)
    val loadingErrorMessage: StateFlow<String?> = _loadingErrorMessage

    private val _scoreGpa = MutableStateFlow<ScoreGpaResponse?>(null)
    val scoreGpa: StateFlow<ScoreGpaResponse?> = _scoreGpa

    private val _autoScoreState = MutableStateFlow(AutoScoreSubscribeState())
    val autoScoreState: StateFlow<AutoScoreSubscribeState> = _autoScoreState

    fun init() {
        viewModelScope.safeLaunch {
            userSelect.init()
            yearSelect.init()
            termSelect.init()
            loadScoreList()
            loadScoreGpa()
            loadAutoScoreStatus()
        }
    }

    fun toggleSortMode() {
        val next = _sortMode.value.next()
        _sortMode.value = next
        _scoreList.value = sortScoreItems(_rawScoreList.value, next)
    }

    fun loadScoreList() {
        fun failed(message: String) {
            logger.w("load score list failed, $message")
            _refreshing.value = false
            _loadingErrorMessage.value = message
            toastMessage(message)
        }
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("load score list failed", throwable)
            val message = if (throwable is HttpRequestTimeoutException) {
                "请求超时，请重试"
            } else {
                throwable.desc()
            }
            failed(message)
        }) {
            val selectedUser = userSelect.getSelectedUser()
            if (selectedUser == null) {
                failed("选择用户为空，请重新选择")
                return@safeLaunch
            }
            val year = yearSelect.getSelectedYear()
            val term = termSelect.getSelectedTerm()
            _refreshing.value = true
            _loadingErrorMessage.value = null
            val list = ScoreRepo.getAllScoreList(selectedUser, year, term)
                .mapIndexed { index, score -> ScoreDisplayItem(index, score) }
            _rawScoreList.value = list
            _scoreList.value = sortScoreItems(list, _sortMode.value)
            _refreshing.value = false
        }
    }

    fun loadScoreGpa() {
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("load score gpa failed", throwable)
        }) {
            val selectedUser = userSelect.getSelectedUser() ?: return@safeLaunch
            val year = yearSelect.getSelectedYear()
            val term = termSelect.getSelectedTerm()
            _scoreGpa.value = ScoreRepo.getGpa(selectedUser, year, term)
        }
    }

    fun selectUser(studentId: String) {
        viewModelScope.safeLaunch {
            userSelect.setSelected(studentId)
        }
    }

    fun selectYear(year: Int) {
        viewModelScope.safeLaunch {
            yearSelect.setSelected(year)
        }
    }

    fun selectTerm(term: Int) {
        viewModelScope.safeLaunch {
            termSelect.setSelected(term)
        }
    }

    fun loadAutoScoreStatus() {
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("load auto score status failed", throwable)
            _autoScoreState.value = AutoScoreSubscribeState(errorMessage = throwable.desc())
        }) {
            _autoScoreState.value = _autoScoreState.value.copy(loading = true, errorMessage = "")
            val response = JobRepo.fetchAutoScoreJobStatus()
            _autoScoreState.value = AutoScoreSubscribeState(
                hasActiveTask = response.hasActiveTask,
                status = response.status,
                expireDate = response.expireDate?.format(dateFormatter),
                nextCheckTime = response.nextCheckTime?.asLocalDateTime()
                    ?.format(chinaDateTimeNoSeconds),
                lastCheckTime = response.lastCheckTime?.asLocalDateTime()
                    ?.format(chinaDateTimeNoSeconds),
                lastCheckResult = response.lastCheckResult,
            )
        }
    }

    fun startAutoScoreSubscribe() {
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("start auto score job failed", throwable)
            toastMessage(throwable.desc())
            _autoScoreState.value = _autoScoreState.value.copy(loading = false)
        }) {
            _autoScoreState.value = _autoScoreState.value.copy(loading = true, errorMessage = "")
            val permissionState = pushManager.requestPermissionIfNeeded()
            if (permissionState == PushPermissionState.DENIED) {
                _autoScoreState.value = _autoScoreState.value.copy(loading = false)
                toastMessage("通知权限未开启，无法订阅成绩变更提醒")
                return@safeLaunch
            }
            JobRepo.startAutoScoreJob()
            toastMessage("成绩变更提醒已开启")
            loadAutoScoreStatus()
        }
    }

    fun stopAutoScoreSubscribe() {
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("stop auto score job failed", throwable)
            toastMessage(throwable.desc())
            _autoScoreState.value = _autoScoreState.value.copy(loading = false)
        }) {
            _autoScoreState.value = _autoScoreState.value.copy(loading = true, errorMessage = "")
            JobRepo.stopAutoScoreJob()
            toastMessage("成绩变更提醒已取消")
            loadAutoScoreStatus()
        }
    }
}

data class AutoScoreSubscribeState(
    val loading: Boolean = false,
    val hasActiveTask: Boolean = false,
    val status: String? = null,
    val expireDate: String? = null,
    val nextCheckTime: String? = null,
    val lastCheckTime: String? = null,
    val lastCheckResult: String? = null,
    val errorMessage: String = "",
)
