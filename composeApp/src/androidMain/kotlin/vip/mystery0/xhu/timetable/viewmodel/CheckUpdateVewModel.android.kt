package vip.mystery0.xhu.timetable.viewmodel

import androidx.lifecycle.viewModelScope
import androidx.work.Data
import androidx.work.WorkManager
import androidx.work.await
import kotlinx.coroutines.Dispatchers
import org.koin.core.component.inject
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.base.startUniqueWork
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.store.setCacheStore
import vip.mystery0.xhu.timetable.model.response.ClientVersion
import vip.mystery0.xhu.timetable.module.desc
import vip.mystery0.xhu.timetable.ui.component.markDownloadStarting
import vip.mystery0.xhu.timetable.ui.component.updateStatus
import vip.mystery0.xhu.timetable.work.DownloadApkWork
import vip.mystery0.xhu.timetable.work.DownloadPatchWork

actual class CheckUpdateVewModel : ComposeViewModel() {
    private val workManager: WorkManager by inject()

    fun download(version: ClientVersion, patch: Boolean) {
        viewModelScope.safeLaunch(Dispatchers.Main.immediate, onException = { error ->
            logger.w("Could not enqueue update download", error)
            updateStatus(version.versionId, "下载失败：${error.desc()}", patch = patch, downloading = false, failed = true)
            true
        }) {
            if (!markDownloadStarting(version.versionId, patch)) return@safeLaunch
            val operation = if (patch) {
                workManager.startUniqueWork<DownloadPatchWork>(
                    Data.Builder()
                        .putString(DownloadPatchWork.ARG_VERSION_ID, version.versionId.toString())
                        .putString(DownloadPatchWork.ARG_VERSION_NAME, version.versionName)
                        .putString(DownloadPatchWork.ARG_VERSION_CODE, version.versionCode.toString())
                        .putLong(DownloadPatchWork.ARG_FILE_SIZE, version.patchSize)
                        .build()
                )
            } else {
                workManager.startUniqueWork<DownloadApkWork>(
                    Data.Builder()
                        .putString(DownloadApkWork.ARG_VERSION_ID, version.versionId.toString())
                        .putString(DownloadApkWork.ARG_VERSION_NAME, version.versionName)
                        .putString(DownloadApkWork.ARG_VERSION_CODE, version.versionCode.toString())
                        .putString(DownloadApkWork.ARG_VERSION_CHECK_MD5, version.checkMd5.toString())
                        .putLong(DownloadApkWork.ARG_FILE_SIZE, version.apkSize)
                        .build()
                )
            }
            operation.await()
        }
    }

    fun ignoreVersion(version: ClientVersion) {
        viewModelScope.safeLaunch {
            setCacheStore { ignoreVersionList = ignoreVersionList + "${version.versionName}-${version.versionCode}" }
        }
    }
}
