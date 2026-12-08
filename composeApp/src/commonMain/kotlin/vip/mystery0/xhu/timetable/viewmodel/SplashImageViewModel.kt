package vip.mystery0.xhu.timetable.viewmodel

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewModelScope
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.isRegularFile
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.io.files.Path
import org.koin.core.component.KoinComponent
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.externalPictureDir
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.config.store.setCacheStore
import vip.mystery0.xhu.timetable.utils.now
import vip.mystery0.xhu.timetable.utils.parseColorHexString

internal const val SPLASH_TIMER_UNINITIALIZED = -1

internal fun shouldNavigateToMainFromSplash(timer: Int): Boolean = timer == 0

internal fun parseSplashBackgroundColor(rawColor: String): Color? =
    rawColor.trim().takeIf { it.isNotEmpty() }?.let {
        runCatching { it.parseColorHexString() }.getOrNull()
    }

internal fun normalizeSplashLocationUrl(rawUrl: String): String? =
    rawUrl.trim().takeIf { it.isNotEmpty() }

internal fun resolveSplashFile(routePath: String, cachedFile: () -> PlatformFile): PlatformFile? {
    // FileKit 可读取当前路径及旧版 iOS 文件 URL；恢复路由时旧沙盒可能已经失效。
    val localUrl = routePath.startsWith("file:///", ignoreCase = true) ||
        routePath.startsWith("file://localhost/", ignoreCase = true)
    if (localUrl || (routePath.isNotBlank() && Path(routePath).isAbsolute)) {
        val fromRoute = try {
            PlatformFile(routePath).takeIf { it.isRegularFile() }
        } catch (_: Exception) {
            null
        }
        if (fromRoute != null) return fromRoute
    }
    return cachedFile().takeIf { it.isRegularFile() }
}

class SplashImageViewModel : ComposeViewModel(), KoinComponent {
    private val _timerState = MutableStateFlow(SPLASH_TIMER_UNINITIALIZED)
    val timerState: StateFlow<Int> = _timerState

    private val _showSplashBackgroundColor = MutableStateFlow<Color?>(null)
    val showSplashBackgroundColor: StateFlow<Color?> = _showSplashBackgroundColor

    private val _showSplashLocationUrl = MutableStateFlow<String?>(null)
    val showSplashLocationUrl: StateFlow<String?> = _showSplashLocationUrl

    private val _showSplashFile = MutableStateFlow<PlatformFile?>(null)
    val showSplashFile: StateFlow<PlatformFile?> = _showSplashFile

    private var timerJob: Job? = null

    fun skip() {
        timerJob?.cancel()
        _timerState.value = 0
    }

    fun hide() {
        timerJob?.cancel()
        viewModelScope.safeLaunch {
            val hideDate = LocalDate.now().plus(7, DateTimeUnit.DAY)
            setCacheStore { hideSplashBefore = hideDate }
            _timerState.value = 0
        }
    }

    fun startInit(
        splashFilePath: String,
        splashId: Long,
    ) {
        timerJob?.cancel()
        timerJob = viewModelScope.safeLaunch {
            val splashList = getCacheStore { splashList }
            val splash = splashList.firstOrNull { it.splashId == splashId }
            if (splash == null || splash.showTime <= 0) {
                _timerState.value = 0
                return@safeLaunch
            }
            val file = resolveSplashFile(splashFilePath) {
                splashCacheFile(PlatformFile(externalPictureDir, "splash"), splashId, splash.imageUrl)
            }
            if (file == null) {
                _timerState.value = 0
                return@safeLaunch
            }
            _showSplashFile.value = file
            _showSplashBackgroundColor.value = parseSplashBackgroundColor(splash.backgroundColor)
            _showSplashLocationUrl.value = normalizeSplashLocationUrl(splash.locationUrl)

            _timerState.value = splash.showTime
            (splash.showTime - 1 downTo 0).forEach {
                delay(1000L)
                _timerState.emit(it)
            }
        }
    }
}