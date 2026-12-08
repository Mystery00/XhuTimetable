package vip.mystery0.xhu.timetable.viewmodel

import co.touchlab.kermit.Logger
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.walk
import io.ktor.client.HttpClient
import io.ktor.client.request.url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import vip.mystery0.xhu.timetable.config.externalPictureDir
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.module.HTTP_CLIENT_FILE
import vip.mystery0.xhu.timetable.module.downloadFileTo
import vip.mystery0.xhu.timetable.utils.isOnline

private object IosSplashDownloader : KoinComponent {
    private val logger = Logger.withTag("IosSplashDownloader")
    private val fileClient: HttpClient by inject(named(HTTP_CLIENT_FILE))
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutex = Mutex()

    fun enqueueDownload() {
        scope.launch {
            if (!mutex.tryLock()) return@launch
            try {
                val dir = PlatformFile(externalPictureDir, "splash")
                if (!dir.exists()) {
                    dir.createDirectories(true)
                }
                val targets = getCacheStore { splashList }.map { splash ->
                    splash.imageUrl to splashCacheFile(dir, splash.splashId, splash.imageUrl)
                }
                clearStaleSplashFiles(dir.walk(), targets.map { it.second })
                val pendingDownloads = targets.filterNot { it.second.isRegularFile() }

                if (pendingDownloads.isEmpty() || !isOnline()) {
                    return@launch
                }

                pendingDownloads.forEach { (imageUrl, targetFile) ->
                    runCatching {
                        publishSplashFile(targetFile) { part ->
                            fileClient.downloadFileTo(saveFile = part, builder = { url(imageUrl) })
                        }
                        logger.i("save splash to ${targetFile.path}")
                    }.onFailure { logger.w("download splash failed: $imageUrl", it) }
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
