package vip.mystery0.xhu.timetable.repository

import co.touchlab.kermit.Logger
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.inject
import vip.mystery0.xhu.timetable.api.CommonApi
import vip.mystery0.xhu.timetable.api.MenuApi
import vip.mystery0.xhu.timetable.base.BaseDataRepo
import vip.mystery0.xhu.timetable.config.Customisable
import vip.mystery0.xhu.timetable.config.coroutine.safeWithContext
import vip.mystery0.xhu.timetable.config.store.GlobalCacheStore
import vip.mystery0.xhu.timetable.config.store.MenuStore
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.config.store.getConfigStore
import vip.mystery0.xhu.timetable.config.store.setCacheStore
import vip.mystery0.xhu.timetable.config.store.setConfigStore
import vip.mystery0.xhu.timetable.enableUpdateCheck
import vip.mystery0.xhu.timetable.platform
import vip.mystery0.xhu.timetable.model.TermStartChangeAlert
import vip.mystery0.xhu.timetable.model.TermStartChangeDetector
import vip.mystery0.xhu.timetable.model.request.ClientInitRequest
import vip.mystery0.xhu.timetable.model.response.ClientVersion
import vip.mystery0.xhu.timetable.model.response.SponsorResponse
import vip.mystery0.xhu.timetable.model.response.TeamMemberResponse
import vip.mystery0.xhu.timetable.model.response.VersionUrl
import vip.mystery0.xhu.timetable.module.desc
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.DurationUnit
import kotlin.time.toDuration

private val logger = Logger.withTag("StartRepo")

sealed interface CheckVersionResult {
    data class Found(val version: ClientVersion) : CheckVersionResult
    data object UpToDate : CheckVersionResult
    data object Offline : CheckVersionResult
    data object Disabled : CheckVersionResult
    data class Failed(val message: String) : CheckVersionResult
}

private fun ClientVersion.isIgnored(ignoredVersions: Set<String>) =
    "$versionName-$versionCode" in ignoredVersions

internal suspend fun checkForVersion(
    enabled: Boolean,
    isOnline: () -> Boolean,
    bypassIgnore: Boolean,
    request: suspend () -> HttpResponse,
    ignoredVersions: suspend () -> Set<String>,
    publish: suspend (ClientVersion) -> Unit,
): CheckVersionResult {
    if (!enabled) return CheckVersionResult.Disabled
    return try {
        if (!isOnline()) return CheckVersionResult.Offline
        val response = request()
        logger.d("Version check HTTP status: ${response.status}")
        check(response.status.isSuccess()) { "服务器返回 HTTP ${response.status.value}" }
        val version = if (response.status == HttpStatusCode.NoContent) null else response.body<ClientVersion>()
        if (version == null || (!bypassIgnore && version.isIgnored(ignoredVersions()))) {
            publish(ClientVersion.EMPTY)
            CheckVersionResult.UpToDate
        } else {
            publish(version)
            CheckVersionResult.Found(version)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.w(e) { "Version check failed" }
        CheckVersionResult.Failed(e.desc())
    }
}

object StartRepo : BaseDataRepo {
    private val commonApi: CommonApi by inject()
    private val menuApi: MenuApi by inject()

    val version = MutableSharedFlow<ClientVersion>(
        replay = 1,
        extraBufferCapacity = 0,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    var pendingTermStartChangeAlert: TermStartChangeAlert?
        get() = GlobalCacheStore.pendingTermStartAlert
        set(value) {
            GlobalCacheStore.pendingTermStartAlert = value
        }

    suspend fun init() {
        initWithResult()
    }

    enum class InitResult { CLOUD, OFFLINE, TIMEOUT }

    suspend fun initWithResult(): InitResult {
        if (!isOnline) {
            localInit()
            return InitResult.OFFLINE
        }
        val clientInitResponse = withTimeoutOrNull(3.toDuration(DurationUnit.SECONDS)) {
            commonApi.clientInit(ClientInitRequest())
        } ?: run {
            localInit()
            return InitResult.TIMEOUT
        }
        val xhuStartTime = clientInitResponse.xhuStartTime

        val oldServerDate = getConfigStore { storedServerTermStartDate }
        val currentCustomDate = getConfigStore { customTermStartDate }
        val customStartDate = if (currentCustomDate.custom) currentCustomDate.data else null

        pendingTermStartChangeAlert = TermStartChangeDetector.detect(
            oldServerDate = oldServerDate,
            newServerDate = xhuStartTime.startDate,
            customStartDate = customStartDate,
            pendingAlert = pendingTermStartChangeAlert,
        )

        setConfigStore {
            customTermStartDate = Customisable.serverDetect(xhuStartTime.startDate)
            customNowYear = Customisable.serverDetect(xhuStartTime.nowYear)
            customNowTerm = Customisable.serverDetect(xhuStartTime.nowTerm)
        }
        val effectiveTermStartDate = getConfigStore { customTermStartDate }
        logger.i(
            "Term start date initialized: serverDate=${xhuStartTime.startDate}, " +
                "effectiveDate=${effectiveTermStartDate.data}, custom=${effectiveTermStartDate.custom}"
        )
        setCacheStore {
            splashList = clientInitResponse.splash
        }
        //新版本处理
        val newVersion = clientInitResponse.latestVersion?.let { version ->
            if (!enableUpdateCheck) {
                return@let null
            }
            version.takeUnless { it.isIgnored(getCacheStore { ignoreVersionList }) }
        }
        version.emit(newVersion ?: ClientVersion.EMPTY)

        //处理菜单
        initMenu()

        //处理节假日数据
        val nowHoliday = clientInitResponse.holiday
        val tomorrowHoliday = clientInitResponse.tomorrowHoliday
        setCacheStore { holiday = (nowHoliday to tomorrowHoliday) }
        return InitResult.CLOUD
    }

    suspend fun initMenu() {
        val menuList = menuApi.list(platform().name)
        MenuStore.updateList(menuList.map { it.toMenu() })
    }

    private suspend fun localInit() {
        logger.i("Initializing with local data due to network issue or timeout.")
        version.emit(ClientVersion.EMPTY)
    }

    suspend fun checkVersion(forceBeta: Boolean, bypassIgnore: Boolean = true): CheckVersionResult =
        checkForVersion(
            enabled = enableUpdateCheck,
            isOnline = { isOnline },
            bypassIgnore = bypassIgnore,
            request = {
                commonApi.checkVersion(
                    checkBeta = forceBeta || getConfigStore { versionChannel.isBeta() },
                    alwaysShowVersion = getCacheStore { alwaysShowNewVersion },
                )
            },
            ignoredVersions = { getCacheStore { ignoreVersionList } },
            publish = version::emit,
        )

    suspend fun getVersionUrl(versionId: Long): VersionUrl =
        withContext(Dispatchers.IO) {
            commonApi.getVersionUrl(versionId)
        }

    suspend fun loadSponsorList(): List<SponsorResponse> {
        if (!isOnline) {
            error("网络未连接，请检查网络后重试")
        }
        return withContext(Dispatchers.IO) {
            commonApi.getSponsorList()
        }
    }

    suspend fun loadTeamMemberList(): List<TeamMemberResponse> {
        if (!isOnline) {
            return getCacheStore { teamMemberList }
        }
        return safeWithContext(EmptyCoroutineContext, onException = {
            Logger.w("loadTeamMemberList failed: ${it.message}")
            true
        }, resultWhenException = { getCacheStore { teamMemberList } }) {
            val teamMemberList = commonApi.getTeamMemberList()
            setCacheStore {
                this.teamMemberList = teamMemberList
            }
            teamMemberList
        }
    }
}
