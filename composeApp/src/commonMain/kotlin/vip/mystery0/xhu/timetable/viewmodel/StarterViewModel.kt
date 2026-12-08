package vip.mystery0.xhu.timetable.viewmodel

import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.atomicMove
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.isDirectory
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.parent
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.toKotlinxIoPath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.io.IOException
import kotlinx.io.files.SystemFileSystem
import org.koin.core.component.KoinComponent
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.config.Customisable
import vip.mystery0.xhu.timetable.config.clearDownloadDir
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.externalPictureDir
import vip.mystery0.xhu.timetable.config.networkErrorHandler
import vip.mystery0.xhu.timetable.config.store.EventBus
import vip.mystery0.xhu.timetable.config.store.GlobalCacheStore
import vip.mystery0.xhu.timetable.config.store.UserStore
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.config.store.setCacheStore
import vip.mystery0.xhu.timetable.config.store.setConfigStore
import vip.mystery0.xhu.timetable.initFeature
import vip.mystery0.xhu.timetable.model.TermStartChangeAlert
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.module.desc
import vip.mystery0.xhu.timetable.repository.StartRepo
import vip.mystery0.xhu.timetable.utils.MIN
import vip.mystery0.xhu.timetable.utils.md5
import vip.mystery0.xhu.timetable.utils.now
import vip.mystery0.xhu.timetable.utils.sha1
import vip.mystery0.xhu.timetable.utils.sha256
import vip.mystery0.xhu.timetable.widget.WidgetRefreshSignal
import kotlin.time.Clock

class StarterViewModel : ComposeViewModel(), KoinComponent {
    private val _allowPrivacy = MutableStateFlow(GlobalCacheStore.allowPrivacy)
    val allowPrivacy: StateFlow<Boolean> = _allowPrivacy

    private val _readyState = MutableStateFlow(ReadyState(loading = true))
    val readyState: StateFlow<ReadyState> = _readyState

    fun allowPrivacy() {
        viewModelScope.safeLaunch {
            initFeature()
            setCacheStore { this.allowPrivacy = true }
            _allowPrivacy.value = true
            EventBus.post(EventType.ALLOW_PRIVACY)
        }
    }

    fun syncTermStartDate() {
        viewModelScope.safeLaunch {
            setConfigStore {
                customTermStartDate = Customisable.clearCustom(LocalDate.MIN)
            }
            StartRepo.pendingTermStartChangeAlert = null
            _readyState.update { it.copy(termStartChangeAlert = null) }
            EventBus.post(EventType.CHANGE_TERM_START_TIME)
            WidgetRefreshSignal.request(invalidate = true)
        }
    }

    fun keepCustomTermStartDate() {
        viewModelScope.safeLaunch {
            StartRepo.pendingTermStartChangeAlert = null
            _readyState.update { it.copy(termStartChangeAlert = null) }
        }
    }

    fun doInitAndReady() {
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("init failed", throwable)
            _readyState.update {
                it.copy(
                    loading = false,
                    errorMessage = throwable.desc(),
                    termStartChangeAlert = StartRepo.pendingTermStartChangeAlert,
                )
            }
        }) {
            val isLogin = UserStore.isLogin()
            _readyState.update { it.copy(isLogin = isLogin) }
            clearDownloadDir()
            doPlatformInit()
            StartRepo.init()
            val alert = StartRepo.pendingTermStartChangeAlert
            val hideTime = getCacheStore { hideSplashBefore }
            if (LocalDate.now() < hideTime) {
                //已经设置了隐藏时间，且当前时间还未到达隐藏时间
                _readyState.update {
                    it.copy(
                        loading = false,
                        splashFile = null,
                        splashId = null,
                        termStartChangeAlert = alert,
                    )
                }
                return@safeLaunch
            }
            val dir = PlatformFile(externalPictureDir, "splash")
            val now = Clock.System.now()
            val cachedSplashList = getCacheStore { splashList }
            if (cachedSplashList.isNotEmpty() || dir.exists()) {
                doCheckDownloadSplash()
            }
            val splashList = cachedSplashList
                .filter { now >= it.startShowTime && now <= it.endShowTime }
                .map {
                    splashCacheFile(dir, it.splashId, it.imageUrl) to it
                }
                .filter { it.first.isRegularFile() }
            val splash = splashList.randomOrNull()
            if (splash == null) {
                _readyState.update {
                    it.copy(
                        loading = false,
                        splashFile = null,
                        splashId = null,
                        termStartChangeAlert = alert,
                    )
                }
                return@safeLaunch
            }
            _readyState.update {
                it.copy(
                    loading = false,
                    splashFile = splash.first,
                    splashId = splash.second.splashId,
                    termStartChangeAlert = alert,
                )
            }
        }
    }
}

private val splashExtension = Regex("[A-Za-z0-9]{1,8}")

internal fun splashCacheFileName(splashId: Long, imageUrl: String, isCached: (String) -> Boolean): String {
    val hash = "${splashId.toString().sha1()}-${imageUrl.md5()}".sha256()
    val urlPath = imageUrl.substringBefore('?').substringBefore('#')
    val path = if ("://" in urlPath) urlPath.substringAfter("://").substringAfter('/', "") else urlPath
    val leaf = path.substringAfterLast('/')
    val extension = leaf.substringAfterLast('.', "").takeIf(splashExtension::matches) ?: "img"
    val name = "$hash.$extension"

    // 旧版把完整 URL 的最后一个点之后的内容拼到文件名，无扩展名时可能生成子目录。
    val oldSuffix = imageUrl.substringAfterLast('.')
    val legacyName = "$hash.$oldSuffix"
    if (legacyName == name || oldSuffix.startsWith('/') || '\\' in oldSuffix || '\u0000' in oldSuffix) return name
    if (legacyName.split('/').any { it.isEmpty() || it == "." || it == ".." || it.encodeToByteArray().size > 255 }) return name
    return if (!isCached(name) && isCached(legacyName)) legacyName else name
}

internal fun splashCacheFile(dir: PlatformFile, splashId: Long, imageUrl: String): PlatformFile =
    PlatformFile(dir, splashCacheFileName(splashId, imageUrl) { PlatformFile(dir, it).isRegularFile() })

internal fun clearStaleSplashFiles(entries: Sequence<PlatformFile>, targets: List<PlatformFile>) {
    // 先快照遍历结果，再反向删除；保留命中文件及其父目录，跳过扫描之后新建的文件。
    val scanned = entries.toList()
    val retained = targets.filter { it.isRegularFile() }.mapTo(mutableSetOf()) { it.path }
    scanned.asReversed().forEach { entry ->
        val path = entry.path
        if (path in retained) {
            entry.parent()?.let { retained.add(it.path) }
        } else {
            try {
                SystemFileSystem.delete(entry.toKotlinxIoPath(), mustExist = false)
            } catch (e: IOException) {
                Logger.w("delete stale splash failed: $path", e)
            }
        }
    }
}

internal suspend fun publishSplashFile(target: PlatformFile, download: suspend (PlatformFile) -> Unit) {
    val part = PlatformFile(requireNotNull(target.parent()), "${target.name}.part")
    try {
        download(part)
        // FileKit 会把目录目标解释为“移动到目录内”；缓存发布只接受文件目标。
        check(!target.isDirectory()) { "Splash cache target is a directory: ${target.path}" }
        part.atomicMove(target)
    } finally {
        SystemFileSystem.delete(part.toKotlinxIoPath(), mustExist = false)
    }
}

expect suspend fun doPlatformInit()

expect suspend fun doCheckDownloadSplash()

data class ReadyState(
    val loading: Boolean = false,
    val isLogin: Boolean = false,
    val splashFile: PlatformFile? = null,
    val splashId: Long? = null,
    val errorMessage: String = "",
    val termStartChangeAlert: TermStartChangeAlert? = null,
) {
    val canNavigate: Boolean
        get() = !loading && termStartChangeAlert == null
}