package vip.mystery0.xhu.timetable.nativeui

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.shareFile
import vip.mystery0.xhu.timetable.fileLogWriter

import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import vip.mystery0.xhu.timetable.utils.now
import kotlinx.serialization.json.*
import org.koin.core.component.KoinComponent
import vip.mystery0.xhu.timetable.base.appVersionName
import vip.mystery0.xhu.timetable.base.publicDeviceId
import vip.mystery0.xhu.timetable.config.Customisable
import vip.mystery0.xhu.timetable.config.FeatureString
import vip.mystery0.xhu.timetable.config.Feature as AppFeature
import vip.mystery0.xhu.timetable.config.store.*
import vip.mystery0.xhu.timetable.config.store.UserStore.withAutoLoginOnce
import vip.mystery0.xhu.timetable.feature.FeatureHub
import vip.mystery0.xhu.timetable.initFeature
import vip.mystery0.xhu.timetable.model.Gender
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.module.HELP_URL
import vip.mystery0.xhu.timetable.module.PRIVACY_URL
import vip.mystery0.xhu.timetable.module.desc
import vip.mystery0.xhu.timetable.platform.ArkTsBridge
import vip.mystery0.xhu.timetable.push.harmonyPushManager
import vip.mystery0.xhu.timetable.push.START_AUTO_SCORE_ERROR
import vip.mystery0.xhu.timetable.push.TEST_PUSH_ERROR
import vip.mystery0.xhu.timetable.push.pushJobErrorMessage
import vip.mystery0.xhu.timetable.repository.JobRepo
import vip.mystery0.xhu.timetable.repository.StartRepo
import vip.mystery0.xhu.timetable.repository.UserRepo
import vip.mystery0.xhu.timetable.ui.theme.ProfileImages
import vip.mystery0.xhu.timetable.utils.MIN
import vip.mystery0.xhu.timetable.utils.md5
import vip.mystery0.xhu.timetable.viewmodel.cachedLaunchSplash
import vip.mystery0.xhu.timetable.viewmodel.discardBrokenSplash
import vip.mystery0.xhu.timetable.viewmodel.doCheckDownloadSplash
import vip.mystery0.xhu.timetable.viewmodel.hideLaunchSplash
import vip.mystery0.xhu.timetable.viewmodel.LoginViewModel
import vip.mystery0.xhu.timetable.viewmodel.MainViewModel
import vip.mystery0.xhu.timetable.viewmodel.PagerProfileViewModel
import vip.mystery0.xhu.timetable.widget.WidgetRefreshSignal
import vip.mystery0.xhu.timetable.widget.WidgetSnapshot
import vip.mystery0.xhu.timetable.widget.WidgetSnapshotRepo
import kotlin.time.Clock

object NativeCore : KoinComponent {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var generation = 0
    private var running = false
    private var runtimeScope: CoroutineScope? = null
    private var startup = NativeStartupState()
    private val termDecisionMutex = Mutex()
    private var mainModel: MainViewModel? = null
    private var homeDate: LocalDate? = null
    private var loginModel: LoginViewModel? = null
    private var homeObserver: Job? = null
    private var profileModel: PagerProfileViewModel? = null
    private var profileObserver: Job? = null
    private val requests = mutableMapOf<String, Job>()
    private val loginMutex = Mutex()
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val widgetSyncRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val reminderSyncRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var refreshReminderExams = false
    private var refreshReminderCourses = false

    @OptIn(FlowPreview::class)
    fun start() {
        dispose()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        running = true
        scope.launch {
            changes.debounce(80).collect {
                ArkTsBridge.call("nativeMessage", "{\"id\":\"\",\"action\":\"changed\"}")
            }
        }
        scope.launch {
            widgetSyncRequests.debounce(250).collect {
                syncWidgetsNow()
            }
        }
        scope.launch {
            WidgetRefreshSignal.changes.drop(1).collect {
                scheduleWidgetSync()
                scheduleReminderSync()
            }
        }
        scope.launch {
            reminderSyncRequests.debounce(300).collect {
                val refresh = refreshReminderExams
                val courses = refreshReminderCourses
                refreshReminderExams = false
                refreshReminderCourses = false
                try {
                    NativeReminders.sync(refresh, courses)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    co.touchlab.kermit.Logger.w("Reminder sync failed", error)
                }
            }
        }
        scope.launch {
            EventBus.flow.collect { event ->
                when (event.peekContent()) {
                    EventType.CHANGE_SHOW_CUSTOM_COURSE -> scheduleReminderSync(refreshCourses = true)
                    EventType.CHANGE_TERM_START_TIME, EventType.CHANGE_CURRENT_YEAR_AND_TERM,
                    EventType.USER_LIST_CHANGED, EventType.CHANGE_MAIN_USER, EventType.MAIN_USER_LOGOUT,
                    EventType.MULTI_MODE_CHANGED, EventType.CHANGE_CAMPUS -> scheduleReminderSync()
                    else -> Unit
                }
                when (event.peekContent()) {
                    EventType.CHANGE_TERM_START_TIME, EventType.CHANGE_SHOW_CUSTOM_COURSE,
                    EventType.CHANGE_SHOW_CUSTOM_THING, EventType.CHANGE_COURSE_COLOR,
                    EventType.CHANGE_CUSTOM_UI, EventType.CHANGE_CURRENT_YEAR_AND_TERM,
                    EventType.CHANGE_SHOW_NOT_THIS_WEEK, EventType.CHANGE_SHOW_STATUS -> {
                        reloadHome()
                        changed()
                    }
                    EventType.USER_LIST_CHANGED, EventType.CHANGE_MAIN_USER,
                    EventType.MAIN_USER_LOGOUT -> {
                        NativeQueries.clearEditorCache()
                        changed()
                    }
                    EventType.UPDATE_NOTICE_CHECK -> profileModel?.checkUnReadNotice()
                    EventType.UPDATE_FEEDBACK_CHECK -> profileModel?.checkUnReadFeedback()
                    else -> Unit
                }
            }
        }
    }

    fun dispatch(request: NativeRequest) {
        check(running) { "应用尚未初始化" }
        check(request.id !in requests) { "请求标识重复" }
        val currentGeneration = generation
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val response = try {
                val timeout = when {
                    request.action == "startAutoScore" || request.action == "testPush" -> Long.MAX_VALUE
                    request.action == "setSetting" && NativeSettings.requestsReminderPermission(
                        request.payload.text("key"), request.payload.text("value")) -> Long.MAX_VALUE
                    request.action == "pickBackground" || (request.action == "avatar" && request.payload.text("mode") == "pick") -> Long.MAX_VALUE
                    request.action in setOf("avatar", "reportLog") -> 180_000L
                    else -> 25_000L
                }
                val data = withTimeout(timeout) { execute(request.action, request.payload) }
                buildJsonObject { put("id", request.id); put("data", data); put("error", "") }
            } catch (_: TimeoutCancellationException) {
                if (request.action == "login") {
                    loginModel?.viewModelScope?.cancel()
                    loginModel = null
                }
                errorResponse(request.id, "操作超时，请检查网络后重试")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = when (request.action) {
                    "startAutoScore" -> pushJobErrorMessage(error, START_AUTO_SCORE_ERROR)
                    "testPush" -> pushJobErrorMessage(error, TEST_PUSH_ERROR)
                    "autoScoreStatus" -> "获取成绩提醒状态失败，请刷新重试"
                    "stopAutoScore" -> "取消结果未确认，请刷新状态"
                    else -> error.desc().take(500)
                }
                errorResponse(request.id, message)
            } finally {
                requests.remove(request.id)
            }
            if (generation == currentGeneration && running) {
                ArkTsBridge.call("nativeMessage", response.toString())
            }
        }
        requests[request.id] = job
        job.start()
    }

    private suspend fun execute(action: String, params: JsonObject): JsonElement {
        when (action) {
            "bootstrap" -> return bootstrap(params.flag("coldStart"))
            "privacy" -> {
                require(params.flag("accepted")) { "请先阅读并同意隐私政策" }
                setCacheStore { allowPrivacy = true }
                return bootstrap()
            }
            "openUrl" -> {
                ArkTsBridge.call("openUrl", params.text("url"))
                return JsonNull
            }
        }
        val editorKind = when (action) {
            "query", "editor", "save", "delete" -> params.text("kind")
            else -> ""
        }
        val editorSession = NativeEditors.sessionFor(editorKind)
        check(getCacheStore { allowPrivacy }) { "请先阅读并同意隐私政策" }
        startRuntime()
        when (action) {
            "retryStartup" -> {
                if (startup.canRetry && StartRepo.pendingTermStartChangeAlert == null) {
                    startCloudInit(checkNotNull(runtimeScope))
                }
                return bootstrap()
            }
            "continueToLogin" -> {
                check(!UserStore.isLogin() && startup.phase == StartupPhase.ERROR &&
                    StartRepo.pendingTermStartChangeAlert == null) { "当前无法跳转登录，请刷新后重试" }
                startup = startup.copy(phase = StartupPhase.READY)
                changed()
                return bootstrap()
            }
            "login" -> return login(params)
            "loginHelpDismiss" -> { loginModel?.dismissHelpDialog(); return JsonNull }
            "hideSplash" -> { hideLaunchSplash(); return JsonNull }
            "discardSplash" -> { discardBrokenSplash(params.text("name")); return JsonNull }
            "reportLog" -> {
                FileKit.shareFile(fileLogWriter.prepareSendFile())
                return JsonNull
            }
            "copyText" -> { ArkTsBridge.call("copyText", params.text("text")); return JsonNull }
            "share" -> { ArkTsBridge.call("shareText", params.text("text")); return JsonNull }
            "feedbackClose" -> { closeNativeFeedback(); return JsonNull }
            "query" -> if (params.text("kind") in setOf("licenses", "sponsors")) return NativeQueries.query(params)
            "termStartDecision" -> {
                decideTermStart(params)
                return JsonNull
            }
        }
        check(UserStore.isLogin()) { "请先登录账号" }
        if (editorSession != null) {
            check(editorSession === NativeEditors.sessionFor(editorKind)) { "账号或隐私状态已变更，请重新进入列表" }
        }
        return when (action) {
            "home" -> homeSnapshot(home())
            "resumeHome" -> {
                scheduleReminderSync()
                val today = LocalDate.now()
                val showTomorrow = getConfigStore { showTomorrowCourseTime }?.let { LocalTime.now() > it } ?: false
                if (mainModel != null && (homeDate != today || mainModel?.showTomorrowCourse?.value != showTomorrow)) {
                    homeDate = today
                    reloadHome()
                }
                profileModel?.checkAllUnread()
                JsonNull
            }
            "clearHomeMessage" -> {
                val model = home()
                if (model.errorMessage.value == params.text("text")) model.errorMessage.value = ""
                JsonNull
            }
            "refresh" -> {
                scheduleReminderSync(refreshExams = true, refreshCourses = true)
                home().errorMessage.value = ""
                home().refreshCloudDataToState()
                JsonNull
            }
            "todayDate" -> {
                home().selectTodayDate(LocalDate.parse(params.text("date")))
                JsonNull
            }
            "week" -> {
                val week = params.number("week")
                require(week in 1..20) { "请选择第1至20周" }
                home().changeCurrentWeek(week)
                JsonNull
            }
            "calendarExportOptions" -> NativeCalendarExport.options()
            "calendarExportEvents" -> NativeCalendarExport.events(params)
            "options" -> NativeQueries.options(params)
            "query" -> if (params.text("kind") == "schoolCalendar") NativeSchoolCalendar.list() else NativeQueries.query(params).also {
                if (params.text("kind") == "exams" && params.number("page", 1) == 1) scheduleReminderSync(refreshExams = true)
            }
            "cacheSchoolCalendar" -> JsonPrimitive(NativeSchoolCalendar.image(params.text("url")))
            "autoScoreStatus" -> nativeJson.encodeToJsonElement(JobRepo.fetchAutoScoreJobStatus())
            "startAutoScore" -> startPushJob { user -> nativeJson.encodeToJsonElement(JobRepo.startAutoScoreJob(user)) }
            "testPush" -> {
                check(getConfigStore { debugMode }) { "请先启用开发者模式" }
                startPushJob { user ->
                    JobRepo.startClientTestJob(user)
                    JsonNull
                }
            }
            "stopAutoScore" -> {
                JobRepo.stopAutoScoreJob()
                JsonNull
            }
            "feedbackOpen", "feedbackReconnect" -> {
                connectNativeFeedback()
                JsonNull
            }
            "feedbackStatus" -> nativeFeedbackStatus()
            "editor" -> NativeQueries.editor(params)
            "save", "delete" -> {
                val result = if (action == "save") NativeQueries.save(params) else NativeQueries.delete(params)
                if (params.text("kind") != "courseColors") home().refreshCloudDataToState()
                changed()
                result
            }
            "feedbackSend" -> NativeQueries.feedbackSend(params).also { changed() }
            "urge" -> NativeQueries.urge(params)
            "settings" -> NativeSettings.snapshot(params.text("kind", "settings"))
            "teamMembers" -> buildJsonObject {
                put("items", nativeJson.encodeToJsonElement(StartRepo.loadTeamMemberList()))
            }
            "copyDeviceId", "testCrash" -> {
                runDeveloperSettingsAction(action, params, getConfigStore { debugMode }, ::publicDeviceId, ArkTsBridge::call)
                JsonNull
            }
            "saveAppearance" -> {
                NativeSettings.saveAppearance(params["values"] as? JsonObject ?: error("界面设置内容无效"))
                mainModel?.reloadTodayAppearance()
                reloadHome()
                changed()
                JsonNull
            }
            "shareSchoolCalendar" -> {
                NativeSettings.shareSchoolCalendar(params.text("url"))
                JsonNull
            }
            "setSetting" -> {
                val key = params.text("key")
                val result = NativeSettings.set(key, params.text("value"))
                if (key in setOf("notifyCourse", "notifyExam", "notifyTime")) return JsonNull
                if (key == "debugMode") return JsonNull
                if (key == "revokePrivacy") {
                    stopRuntime()
                    try {
                        harmonyPushManager.revoke()
                    } finally {
                        changed()
                        NativeReminders.clearOutdated()
                    }
                    return JsonNull
                }
                if (key in setOf("termStartDate", "resetTermStartDate")) scheduleReminderSync()
                if (key in setOf("multiAccountMode", "yearTerm")) syncReminderOwner()
                if (key in setOf("disablePoems", "showPoemsTranslate", "resetPoemsToken")) mainModel?.reloadPoems()
                reloadHome()
                if (key in setOf("yearTerm", "campus", "multiAccountMode", "showCustomCourseOnWeek", "showCustomThing")) {
                    scheduleReminderSync()
                    home().refreshCloudDataToState()
                }
                changed()
                result
            }
            "account" -> account(params)
            "avatar" -> avatar(params)
            "pickBackground" -> {
                val path = ArkTsBridge.call("pickImage", "background")
                if (path.isNotBlank()) {
                    NativeImageFiles.setBackground(path)
                    changed()
                }
                JsonNull
            }
            else -> error("不支持此操作")
        }
    }

    private suspend fun bootstrap(coldStart: Boolean = false): JsonObject {
        val privacy = getCacheStore { allowPrivacy }
        if (privacy) startRuntime() else if (coldStart) scheduleReminderSync()
        val user = if (privacy) UserStore.getMainUser() else null
        val state = if (privacy) startup else NativeStartupState()
        val alert = if (state.canShowTermAlert) StartRepo.pendingTermStartChangeAlert else null
        val splash = if (coldStart && state.phase == StartupPhase.READY && user != null) try {
            cachedLaunchSplash()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } else null
        scheduleWidgetSync()
        val avatar = getConfigStore { customAvatar }.ifBlank {
            val suffix = (user?.info?.name.orEmpty().md5().take(2).toInt(16) % 4) + 1
            "builtin:${if (user?.info?.gender == Gender.FEMALE) "girl" else "boy"}$suffix"
        }
        val profile = if (state.phase == StartupPhase.READY && user != null) profile() else null
        return buildJsonObject {
            put("privacy", privacy)
            put("startupPhase", state.phase.value)
            put("startupError", state.error)
            put("startupRetrying", state.retrying)
            put("loggedIn", user != null)
            put("version", appVersionName())
            put("nightMode", getConfigStore { nightMode.name })
            splash?.let { put("splash", it) }
            put("loginLabel", if (privacy) FeatureString.LOGIN_LABEL.getValue() else "")
            put("helpUrl", HELP_URL)
            put("privacyUrl", PRIVACY_URL)
            put("avatar", avatar)
            put("customAvatar", getConfigStore { customAvatar })
            put("users", if (privacy) userSummaries() else JsonArray(emptyList()))
            put("menuGroups", profileMenus(profile?.menu?.value.orEmpty(),
                profile?.hasUnReadNotice?.value == true, profile?.hasUnReadFeedback?.value == true))
            put("multiAccount", getConfigStore { multiAccountMode })
            put("todayAccountTemplate", getConfigStore { customAccountTitle.todayTemplate })
            put("weekAccountTemplate", getConfigStore { customAccountTitle.weekTemplate })
            if (alert != null) {
                put("termAlert", buildJsonObject {
                    put("oldDate", alert.oldServerDate.toString())
                    put("newDate", alert.newServerDate.toString())
                    put("customDate", alert.customDate.toString())
                    put("serverChangeDescription", alert.serverChangeDescription)
                    put("customDiffDescription", alert.customDiffDescription)
                    put("message", "学校开学日期已${alert.serverChangeDescription}，当前自定义日期${alert.customDiffDescription}。是否同步学校的新日期？")
                })
            }
        }
    }

    internal fun initializePush() {
        runtimeScope?.launch {
            try {
                harmonyPushManager.initialize()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Logger.w("Push initialization failed")
            }
        }
    }

    private suspend fun startPushJob(submit: suspend (User) -> JsonElement): JsonElement {
        val runtime = checkNotNull(runtimeScope) { "请先阅读并同意隐私政策" }
        val studentId = UserStore.getMainUser()?.studentId ?: error("请先登录账号")
        // 权限弹窗可能长时间挂起。撤回隐私授权时取消整个提交过程，账号切换时提示重新操作。
        return try {
            runtime.async {
                harmonyPushManager.withNotificationPermission {
                    val user = UserStore.getMainUser()
                    check(user != null && user.studentId == studentId) { "主账号已变更，请重新操作" }
                    submit(user)
                }
            }.await()
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            error("隐私授权已变更，请重新操作")
        }
    }

    private fun startRuntime() {
        if (runtimeScope != null) return
        val runtime = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        runtimeScope = runtime
        initializePush()
        scheduleReminderSync()
        startCloudInit(runtime)
        initFeature()
        var poemsEnabled = AppFeature.JRSC.isEnabled()
        runtime.launch {
            FeatureHub.features.drop(1).collect {
                val enabled = AppFeature.JRSC.isEnabled()
                if (enabled != poemsEnabled) {
                    poemsEnabled = enabled
                    mainModel?.reloadPoems()
                }
                changed()
            }
        }
        FeatureHub.start(runtime)
        runtime.launch {
            try {
                ArkTsBridge.call("setColorMode", getConfigStore { nightMode.name })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w("Failed to apply startup color mode", error)
            }
        }
    }

    private fun startCloudInit(runtime: CoroutineScope) {
        startup = startup.begin()
        changed()
        runtime.launch {
            val failure = try {
                when (StartRepo.initWithResult()) {
                    StartRepo.InitResult.CLOUD -> ""
                    StartRepo.InitResult.OFFLINE -> "网络未连接，无法获取云端课表配置"
                    StartRepo.InitResult.TIMEOUT -> "获取云端课表配置超时"
                }
            } catch (_: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                "获取云端课表配置超时"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w("Cloud startup failed", error)
                "云端课表初始化失败，请稍后重试"
            }
            val hasSession = failure.isNotEmpty() && try {
                UserStore.isLogin()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w("Cannot read local session for offline startup", error)
                false
            }
            currentCoroutineContext().ensureActive()
            startup = startup.finish(failure, hasSession)
            changed()
            reloadHome()
            scheduleReminderSync()
            try {
                doCheckDownloadSplash()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w("Splash cache refresh failed", error)
            }
        }
    }

    private suspend fun decideTermStart(params: JsonObject) = termDecisionMutex.withLock {
        check(startup.canShowTermAlert) { "正在获取开学时间，请稍后重试" }
        val alert = StartRepo.pendingTermStartChangeAlert ?: return@withLock
        check(params.text("oldDate") == alert.oldServerDate.toString() &&
            params.text("newDate") == alert.newServerDate.toString() &&
            params.text("customDate") == alert.customDate.toString()) { "开学日期已变化，请重新确认" }
        val sync = (params["sync"] as? JsonPrimitive)?.booleanOrNull ?: error("请选择开学日期处理方式")
        if (sync) {
            setConfigStore {
                val previous = customTermStartDate
                customTermStartDate = Customisable.clearCustom(LocalDate.MIN)
                try {
                    StartRepo.pendingTermStartChangeAlert = null
                } catch (error: Exception) {
                    // 决策记录未能提交，恢复原日期以便重新选择任一操作。
                    if (previous.custom) customTermStartDate = previous
                    throw error
                }
            }
            EventBus.post(EventType.CHANGE_TERM_START_TIME)
            WidgetRefreshSignal.request(invalidate = true)
        } else {
            StartRepo.pendingTermStartChangeAlert = null
        }
        changed()
    }

    private suspend fun login(params: JsonObject): JsonObject = loginMutex.withLock {
        val username = params.text("username").trim()
        val password = params.text("password")
        require(username.isNotBlank()) { "请输入学号" }
        require(password.isNotBlank()) { "请输入密码" }
        val model = loginModel ?: getKoin().get<LoginViewModel>().also { loginModel = it; it.init() }
        model.login(username, password)
        val state = model.loginState.first { !it.loading }
        if (state.success) {
            syncReminderOwner()
            resetHome()
            home().refreshCloudDataToState()
            changed()
        }
        buildJsonObject {
            put("success", state.success)
            put("error", state.errorMessage)
            put("showHelp", state.showHelpDialog)
        }
    }

    private suspend fun account(params: JsonObject): JsonElement {
        val id = params.text("id")
        val user = UserStore.getUserByStudentId(id) ?: error("账号不存在或已退出登录")
        val operation = params.text("operation")
        when (operation) {
            "main" -> UserStore.setMainUser(user)
            "logout" -> UserStore.logout(id)
            "refresh" -> {
                val info = user.withAutoLoginOnce { token -> UserRepo.reloadUserInfo(token) }
                val latestUser = UserStore.getUserByStudentId(id) ?: error("账号已退出登录")
                UserStore.updateUser(latestUser.copy(info = info))
            }
            else -> error("账号操作无效")
        }
        if (operation == "refresh") {
            scheduleReminderSync()
        } else {
            NativeQueries.clearEditorCache()
            syncReminderOwner()
        }
        closeNativeFeedback()
        resetHome()
        if (UserStore.isLogin()) home().refreshCloudDataToState()
        changed()
        return JsonNull
    }

    private suspend fun avatar(params: JsonObject): JsonElement {
        val value = when (params.text("mode")) {
            "reset" -> ""
            "builtin" -> {
                val key = params.text("value").removePrefix(ProfileImages.BUILTIN_PREFIX)
                require(ProfileImages.findBuiltin(key) != null) { "头像选项无效" }
                ProfileImages.BUILTIN_PREFIX + key
            }
            "pick" -> {
                val path = ArkTsBridge.call("pickImage", "avatar")
                if (path.isBlank()) return JsonNull
                ProfileImages.FILE_PREFIX + path
            }
            else -> error("头像操作无效")
        }
        NativeImageFiles.setAvatar(value)
        changed()
        return JsonNull
    }

    private fun home(): MainViewModel {
        return mainModel ?: getKoin().get<MainViewModel>().also { model ->
            mainModel = model
            homeDate = LocalDate.now()
            homeObserver = scope.launch {
                val flows: List<Flow<*>> = listOf(
                    model.selectedTodayHeaderText, model.todayWeekDays, model.isTodayDateCustomSelected,
                    model.classTimeSlots, model.week, model.actualCurrentWeek, model.todayCourse,
                    model.todayThing, model.allWeekTables, model.calendarList, model.practicalCourseList,
                    model.loading, model.errorMessage, model.poems, model.holiday, model.emptyUser,
                    model.enableCalendarView, model.multiAccountMode, model.showTomorrowCourse,
                )
                merge(*flows.map { it.drop(1).map { Unit } }.toTypedArray()).collect { changed() }
            }
        }
    }

    private fun profile(): PagerProfileViewModel = profileModel ?: getKoin().get<PagerProfileViewModel>().also { model ->
        profileModel = model
        profileObserver = scope.launch {
            merge(model.menu.drop(1).map { Unit }, model.hasUnReadNotice.drop(1).map { Unit },
                model.hasUnReadFeedback.drop(1).map { Unit }).collect { changed() }
        }
        model.checkAllUnread()
    }

    private fun reloadHome() {
        mainModel?.apply {
            loadConfig()
            checkMainUser()
            calculateTodayTitle()
            loadTodayHoliday()
            loadLocalDataToState()
        }
    }

    private fun resetHome() {
        homeObserver?.cancel()
        homeObserver = null
        mainModel?.viewModelScope?.cancel()
        mainModel = null
        profileObserver?.cancel()
        profileObserver = null
        profileModel?.viewModelScope?.cancel()
        profileModel = null
    }

    private fun changed() {
        changes.tryEmit(Unit)
        scheduleWidgetSync()
    }

    private fun scheduleWidgetSync() {
        widgetSyncRequests.tryEmit(Unit)
    }

    private fun scheduleReminderSync(refreshExams: Boolean = false, refreshCourses: Boolean = false) {
        if (refreshExams) refreshReminderExams = true
        if (refreshCourses) refreshReminderCourses = true
        reminderSyncRequests.tryEmit(Unit)
    }

    private suspend fun syncReminderOwner() {
        try {
            NativeReminders.clearOutdated()
        } finally {
            scheduleReminderSync()
        }
    }

    private suspend fun syncWidgetsNow() {
        if (!running) return
        try {
            val privacy = getCacheStore { allowPrivacy }
            val snapshot = if (!privacy) {
                WidgetSnapshot.empty("loggedOut", Clock.System.now().toEpochMilliseconds())
            } else {
                WidgetSnapshotRepo.generate()
            }
            ArkTsBridge.call("syncWidgetSnapshot", snapshot.encode())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 小组件同步失败不应阻断主流程。
        }
    }

    private fun stopRuntime() {
        runtimeScope?.cancel()
        runtimeScope = null
        startup = NativeStartupState()
        resetHome()
        loginModel?.viewModelScope?.cancel()
        loginModel = null
        invalidateNativeFeedback()
        NativeQueries.dispose()
    }

    fun dispose() {
        running = false
        generation++
        stopRuntime()
        scope.cancel()
        requests.clear()
    }

    private fun errorResponse(id: String, message: String): JsonObject = buildJsonObject {
        put("id", id)
        put("data", JsonNull)
        put("error", message)
    }
}
