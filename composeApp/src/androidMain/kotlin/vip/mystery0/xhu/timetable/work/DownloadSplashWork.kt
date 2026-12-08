package vip.mystery0.xhu.timetable.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.isRegularFile
import io.github.vinceglb.filekit.path
import io.github.vinceglb.filekit.walk
import io.ktor.client.HttpClient
import io.ktor.client.request.url
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import vip.mystery0.xhu.timetable.config.externalPictureDir
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.module.HTTP_CLIENT_FILE
import vip.mystery0.xhu.timetable.module.downloadFileTo
import vip.mystery0.xhu.timetable.viewmodel.clearStaleSplashFiles
import vip.mystery0.xhu.timetable.viewmodel.splashCacheFile

class DownloadSplashWork(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams), KoinComponent {
    companion object {
        private const val TAG = "DownloadSplashWork"
    }

    private val fileClient: HttpClient by inject(named(HTTP_CLIENT_FILE))

    override suspend fun doWork(): Result {
        val dir = PlatformFile(externalPictureDir, "splash")
        if (!dir.exists()) {
            dir.createDirectories(true)
        }
        val targets = getCacheStore { splashList }.map { splash ->
            splash.imageUrl to splashCacheFile(dir, splash.splashId, splash.imageUrl)
        }
        clearStaleSplashFiles(dir.walk(), targets.map { it.second })
        val splashList = targets.filterNot { it.second.isRegularFile() }
        if (splashList.isEmpty()) {
            return Result.success()
        }
        splashList.forEach {
            fileClient.downloadFileTo(
                saveFile = it.second,
                builder = {
                    url(it.first)
                },
            )
            Log.i(TAG, "save splash to ${it.second.path}")
        }
        return Result.success()
    }
}
