package vip.mystery0.xhu.timetable.viewmodel

import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.nameWithoutExtension
import io.github.vinceglb.filekit.parent
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.write
import io.ktor.client.HttpClient
import io.ktor.client.request.url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.config.checkEqual
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.customImageDir
import vip.mystery0.xhu.timetable.config.externalPictureDir
import vip.mystery0.xhu.timetable.config.ktor.FileDownloadProgressState
import vip.mystery0.xhu.timetable.config.networkErrorHandler
import vip.mystery0.xhu.timetable.config.store.EventBus
import vip.mystery0.xhu.timetable.config.store.getConfigStore
import vip.mystery0.xhu.timetable.config.store.setConfigStore
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.model.response.BackgroundResponse
import vip.mystery0.xhu.timetable.module.HTTP_CLIENT_FILE
import vip.mystery0.xhu.timetable.module.desc
import vip.mystery0.xhu.timetable.module.downloadFileTo
import vip.mystery0.xhu.timetable.repository.BackgroundRepo
import vip.mystery0.xhu.timetable.ui.theme.XhuImages
import vip.mystery0.xhu.timetable.utils.formatFileSize
import vip.mystery0.xhu.timetable.utils.md5
import vip.mystery0.xhu.timetable.utils.sha1
import vip.mystery0.xhu.timetable.utils.sha256
import kotlin.time.Clock

internal fun resolveSelectedBackgroundId(
    backgrounds: List<Background>,
    isCustomImage: Boolean,
    fileNameWithoutExtension: String?,
): Long {
    if (isCustomImage) return -1L
    if (fileNameWithoutExtension.isNullOrBlank()) return 0L
    return backgrounds.firstOrNull {
        it.backgroundId > 0L && fileNameWithoutExtension == it.getHashKey()
    }?.backgroundId ?: 0L
}

internal fun sanitizeBackgroundExtension(url: String): String {
    val cleanUrl = url.substringBefore("?").substringBefore("#")
    val ext = cleanUrl.substringAfterLast(".", "")
    return if (ext.isNotBlank() && ext.length <= 8 && ext.all { it.isLetterOrDigit() }) {
        ext.lowercase()
    } else {
        "jpg"
    }
}

class BackgroundViewModel : ComposeViewModel() {
    private val fileClient: HttpClient by inject(named(HTTP_CLIENT_FILE))

    private var backgroundList: ArrayList<BackgroundResponse> = ArrayList()

    private val _backgroundListState = MutableStateFlow(BackgroundListState())
    val backgroundListState: StateFlow<BackgroundListState> = _backgroundListState

    private val _progressState =
        MutableStateFlow(DownloadProgressState(FileDownloadProgressState(), finished = true))
    val progressState: StateFlow<DownloadProgressState> = _progressState

    fun init() {
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("load background list failed", throwable)
            _backgroundListState.value = _backgroundListState.value.replaceMessage(
                throwable.desc()
            )
        }) {
            _progressState.value =
                DownloadProgressState(FileDownloadProgressState(), finished = true)
            _backgroundListState.value = _backgroundListState.value.loadWithList(true)
            val list = BackgroundRepo.getList()

            backgroundList.clear()
            backgroundList.addAll(list)
            val (backgrounds, selectedBackgroundId) = generateList()
            _backgroundListState.value = BackgroundListState(
                backgroundList = backgrounds,
                selectedBackgroundId = selectedBackgroundId,
            )
        }
    }

    private suspend fun generateList(): Pair<List<Background>, Long> {
        var backgroundFile = getConfigStore { backgroundImage }
        val resultList =
            ArrayList(backgroundList.map {
                Background(
                    it.backgroundId,
                    it.resourceId,
                    thumbnailUrl = it.thumbnailUrl,
                    imageUrl = it.imageUrl,
                )
            })
        resultList.add(
            0,
            Background(0, 0L, imageResUri = XhuImages.defaultBackgroundImageUri)
        )
        var isCustomImage = false
        backgroundFile?.let {
            val parent = runCatching { it.parent() }
                .onFailure { Logger.w("get file parent failed") }
                .getOrNull()
            if (parent != null && parent.checkEqual(customImageDir)) {
                //自定义的背景图，添加到第2位
                resultList.add(
                    1,
                    Background(-1, -1L, thumbnailUrl = it.absolutePath())
                )
                isCustomImage = true
            } else if (parent == null) {
                backgroundFile = null
            }
        }
        val selectedBackgroundId = resolveSelectedBackgroundId(
            backgrounds = resultList,
            isCustomImage = isCustomImage,
            fileNameWithoutExtension = backgroundFile?.nameWithoutExtension,
        )
        return resultList to selectedBackgroundId
    }

    fun setCustomBackground(bytes: ByteArray) {
        if (_backgroundListState.value.loading || !_progressState.value.finished) return
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("set custom background failed", throwable)
            _backgroundListState.value = _backgroundListState.value.replaceMessage(
                throwable.desc()
            )
        }) {
            _backgroundListState.value = _backgroundListState.value.loadWithList(true)
            val cacheImageFile = withContext(Dispatchers.IO) {
                val file = PlatformFile(
                    customImageDir,
                    "background-${Clock.System.now().toEpochMilliseconds()}.jpg"
                )
                if (!customImageDir.exists()) {
                    customImageDir.createDirectories(true)
                }
                file.write(bytes)
                file
            }
            clearOldCustomImage()
            setConfigStore { backgroundImage = cacheImageFile }
            val (backgrounds, selectedBackgroundId) = generateList()
            _backgroundListState.value =
                BackgroundListState(
                    backgroundList = backgrounds,
                    selectedBackgroundId = selectedBackgroundId,
                    errorMessage = "背景图设置成功"
                )
            EventBus.post(EventType.CHANGE_MAIN_BACKGROUND)
        }
    }

    fun setBackground(backgroundId: Long) {
        if (_backgroundListState.value.loading || !_progressState.value.finished) return
        viewModelScope.safeLaunch(onException = networkErrorHandler { throwable ->
            logger.w("set background failed", throwable)
            _backgroundListState.value = _backgroundListState.value.replaceMessage(
                throwable.desc()
            )
            _progressState.value =
                DownloadProgressState(
                    FileDownloadProgressState(),
                    finished = true,
                )
        }) {
            val currentState = _backgroundListState.value
            val nowList = currentState.backgroundList
            val currentSelectedId = currentState.selectedBackgroundId
            val selected = nowList.find { it.backgroundId == backgroundId } ?: return@safeLaunch
            if (currentSelectedId == backgroundId || backgroundId == -1L) {
                return@safeLaunch
            }
            _backgroundListState.value = currentState.loadWithList(true)
            try {
                when (backgroundId) {
                    0L -> {
                        clearOldCustomImage()
                        setConfigStore { backgroundImage = null }
                    }

                    else -> {
                        val url = selected.imageUrl
                        val file = withContext(Dispatchers.IO) {
                            val dir = PlatformFile(externalPictureDir, "background")
                            if (!dir.exists()) {
                                dir.createDirectories(true)
                            }
                            val extension = sanitizeBackgroundExtension(url)
                            PlatformFile(dir, "${selected.getHashKey()}.${extension}")
                        }
                        val alreadyCached = withContext(Dispatchers.IO) {
                            runCatching { file.exists() && file.size() > 0L }.getOrDefault(false)
                        }
                        if (!alreadyCached) {
                            _progressState.value =
                                DownloadProgressState(
                                    FileDownloadProgressState(),
                                    text = "正在获取下载地址...",
                                    finished = false,
                                )
                            withContext(Dispatchers.IO) {
                                fileClient.downloadFileTo(
                                    saveFile = file,
                                    builder = {
                                        url(url)
                                    },
                                    progress = { progress ->
                                        val text = buildString {
                                            append("下载进度：")
                                            append(progress.received.formatFileSize())
                                            append("/")
                                            append(progress.total.formatFileSize())
                                            append(" ")
                                            append(progress.progress.toInt())
                                            append("%")
                                        }
                                        _progressState.value = DownloadProgressState(
                                            progress = progress,
                                            text = text,
                                            finished = false,
                                        )
                                    }
                                )
                            }
                        }
                        clearOldCustomImage()
                        setConfigStore { backgroundImage = file }
                    }
                }
                val (backgrounds, selectedBackgroundId) = generateList()
                _backgroundListState.value =
                    BackgroundListState(
                        backgroundList = backgrounds,
                        selectedBackgroundId = selectedBackgroundId,
                        errorMessage = "背景图设置成功"
                    )
                EventBus.post(EventType.CHANGE_MAIN_BACKGROUND)
            } finally {
                _progressState.value =
                    DownloadProgressState(
                        FileDownloadProgressState(),
                        finished = true,
                    )
            }
        }
    }

    fun clearErrorMessage() {
        _backgroundListState.value = _backgroundListState.value.copy(errorMessage = "")
    }

    suspend fun clearOldCustomImage() {
        val oldImageFile = getConfigStore { backgroundImage } ?: return
        val parent = runCatching { oldImageFile.parent() }
            .onFailure { Logger.w("get file parent failed") }
            .getOrNull()
        if (parent != null && parent.checkEqual(customImageDir)) {
            withContext(Dispatchers.IO) {
                runCatching { oldImageFile.delete() }
                    .onFailure { Logger.w("delete old custom image failed") }
            }
        }
    }
}

data class BackgroundListState(
    val loading: Boolean = false,
    val backgroundList: List<Background> = emptyList(),
    val selectedBackgroundId: Long? = null,
    val errorMessage: String = "",
) {
    fun loadWithList(loading: Boolean) = copy(
        loading = loading,
        errorMessage = "",
    )

    fun replaceMessage(message: String) = copy(
        loading = false,
        errorMessage = message,
    )
}

data class Background(
    val backgroundId: Long,
    val resourceId: Long,
    val thumbnailUrl: String = "",
    val imageUrl: String = "",
    val imageResUri: String? = null,
) {
    fun getHashKey(): String {
        val name = "${backgroundId.toString().sha1()}-${thumbnailUrl.md5()}+${resourceId}"
        return name.sha256()
    }
}

data class DownloadProgressState(
    val progress: FileDownloadProgressState,
    val text: String = "正在下载...",
    val finished: Boolean = true,
)
