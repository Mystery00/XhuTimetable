package vip.mystery0.xhu.timetable.viewmodel

import co.touchlab.kermit.Logger
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.list
import io.ktor.client.HttpClient
import io.ktor.client.request.url
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import platform.Foundation.NSFileManager
import vip.mystery0.xhu.timetable.config.externalPictureDir
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.module.HTTP_CLIENT_FILE
import vip.mystery0.xhu.timetable.module.downloadFileTo
import vip.mystery0.xhu.timetable.utils.isOnline
import vip.mystery0.xhu.timetable.utils.md5
import vip.mystery0.xhu.timetable.utils.sha1
import vip.mystery0.xhu.timetable.utils.sha256

private object IosSplashDownloader : KoinComponent {
    private val logger = Logger.withTag("IosSplashDownloader")
    private val fileClient: HttpClient by inject(named(HTTP_CLIENT_FILE))
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutex = Mutex()

    @OptIn(ExperimentalForeignApi::class)
    fun enqueueDownload() {
        scope.launch {
            if (!mutex.tryLock()) return@launch
            try {
                val dir = PlatformFile(externalPictureDir, "splash")
                if (!dir.exists()) {
                    dir.createDirectories(true)
                }
                val existingFiles = runCatching { dir.list().toMutableList() }
                    .getOrElse { mutableListOf() }
                val pendingDownloads = getCacheStore { splashList }
                    .map { splash ->
                        val extension = splash.imageUrl.substringAfterLast(".")
                        val name = "${splash.splashId.toString().sha1()}-${splash.imageUrl.md5()}"
                        val targetFile = PlatformFile(dir, "${name.sha256()}.${extension}")
                        existingFiles.removeAll { it.absolutePath() == targetFile.absolutePath() }
                        splash.imageUrl to targetFile
                    }
                    .filter { (_, targetFile) -> !targetFile.exists() }

                // 清理已过期或服务端已下线的启动图缓存以及残留临时文件
                existingFiles.forEach { staleFile ->
                    runCatching { staleFile.delete() }
                        .onFailure { logger.w("delete stale splash failed: ${staleFile.absolutePath()}", it) }
                }

                if (pendingDownloads.isEmpty() || !isOnline()) {
                    return@launch
                }

                val fileManager = NSFileManager.defaultManager
                pendingDownloads.forEach { (imageUrl, targetFile) ->
                    val tempFile = PlatformFile(dir, "${targetFile.absolutePath().substringAfterLast('/')}.part")
                    runCatching {
                        if (tempFile.exists()) {
                            tempFile.delete()
                        }
                        fileClient.downloadFileTo(
                            saveFile = tempFile,
                            builder = { url(imageUrl) },
                        )
                        val targetPath = targetFile.absolutePath()
                        if (fileManager.fileExistsAtPath(targetPath)) {
                            fileManager.removeItemAtPath(targetPath, null)
                        }
                        val moved = fileManager.moveItemAtPath(tempFile.absolutePath(), targetPath, null)
                        if (!moved) {
                            error("move splash temp file failed: $targetPath")
                        }
                        logger.i("save splash to $targetPath")
                    }.onFailure { throwable ->
                        logger.w("download splash failed: $imageUrl", throwable)
                        runCatching {
                            if (tempFile.exists()) {
                                tempFile.delete()
                            }
                        }
                    }
                }
            } catch (throwable: Throwable) {
                logger.w("check download splash failed", throwable)
            } finally {
                mutex.unlock()
            }
        }
    }
}

actual suspend fun doPlatformInit() {
}

actual suspend fun doCheckDownloadSplash() {
    IosSplashDownloader.enqueueDownload()
}
