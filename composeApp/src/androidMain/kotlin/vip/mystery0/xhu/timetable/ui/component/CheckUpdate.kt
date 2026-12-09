package vip.mystery0.xhu.timetable.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.store.GlobalCacheStore
import vip.mystery0.xhu.timetable.config.store.GlobalConfigStore
import vip.mystery0.xhu.timetable.model.response.ClientVersion
import vip.mystery0.xhu.timetable.ui.component.dialog.XhuDialog
import vip.mystery0.xhu.timetable.ui.component.dialog.rememberXhuDialogState
import vip.mystery0.xhu.timetable.utils.forceExit
import vip.mystery0.xhu.timetable.utils.formatFileSize
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class DownloadUpdateState(
    val versionId: Long? = null,
    val downloading: Boolean = false,
    val indeterminate: Boolean = false,
    val totalSize: Long = 0L,
    val downloaded: Long = 0L,
    val patch: Boolean = false,
    val progress: Int = 0,
    val status: String = "",
    val failed: Boolean = false,
)

typealias DownloadObserver = suspend (DownloadUpdateState) -> Unit

private val downloadStateFlow = MutableStateFlow(DownloadUpdateState())

private val observerIdGenerator = AtomicLong(0L)
private val apkDownloadObserver = ConcurrentHashMap<Long, DownloadObserver>()
private val patchDownloadObserver = ConcurrentHashMap<Long, DownloadObserver>()

private val coroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

fun addDownloadObserver(
    patchObserver: Boolean = true,
    listener: suspend (DownloadUpdateState) -> Unit
): Long {
    val key = observerIdGenerator.incrementAndGet()
    if (patchObserver) {
        patchDownloadObserver[key] = listener
    } else {
        apkDownloadObserver[key] = listener
    }
    return key
}

fun removeDownloadObserver(
    patchObserver: Boolean = true,
    observerId: Long,
) {
    if (patchObserver) {
        patchDownloadObserver.remove(observerId)
    } else {
        apkDownloadObserver.remove(observerId)
    }
}

internal fun markDownloadStarting(versionId: Long, patch: Boolean): Boolean {
    val previous = downloadStateFlow.value
    if (previous.downloading) return false
    val starting = DownloadUpdateState(
        versionId = versionId,
        downloading = true,
        indeterminate = true,
        patch = patch,
        status = "正在准备下载…",
    )
    return downloadStateFlow.compareAndSet(previous, starting)
}

fun resetDownloadState() {
    downloadStateFlow.value = DownloadUpdateState()
}

fun updateObserverProgress(state: DownloadUpdateState) {
    // 同步保序更新 UI 状态，避免并发协程乱序覆盖进度
    downloadStateFlow.value = state
    val observers = if (state.patch) {
        patchDownloadObserver.values.toList()
    } else {
        apkDownloadObserver.values.toList()
    }
    if (observers.isNotEmpty()) {
        coroutineScope.safeLaunch {
            observers.forEach { it(state) }
        }
    }
}

fun updateStatus(
    versionId: Long?,
    status: String,
    patch: Boolean = false,
    progress: Int = 0,
    downloading: Boolean = true,
    indeterminate: Boolean = progress <= 0 && downloading,
    failed: Boolean = false,
) {
    val current = downloadStateFlow.value.takeIf { it.versionId == versionId }
    downloadStateFlow.value = DownloadUpdateState(
        versionId = versionId,
        downloading = downloading,
        indeterminate = indeterminate,
        totalSize = current?.totalSize ?: 0L,
        downloaded = current?.downloaded ?: 0L,
        patch = patch,
        progress = progress.coerceIn(0, 100),
        status = status,
        failed = failed,
    )
}

internal fun DownloadUpdateState.forVersion(id: Long): DownloadUpdateState = when {
    versionId == id -> this
    downloading -> DownloadUpdateState(downloading = true, indeterminate = true, status = "正在下载其他版本，请稍候")
    else -> DownloadUpdateState()
}

@Composable
fun CheckUpdate(
    version: ClientVersion,
    onDownload: (patch: Boolean) -> Unit,
    onIgnore: () -> Unit,
    onClose: () -> Unit,
) {
    val dialog = rememberXhuDialogState(initialVisible = true)
    val activeDownload by downloadStateFlow.collectAsState()
    val progress = activeDownload.forVersion(version.versionId)
    val canDismiss = !version.forceUpdate || (GlobalConfigStore.debugMode && GlobalCacheStore.alwaysShowNewVersion)
    fun close() {
        if (!downloadStateFlow.value.downloading) resetDownloadState()
        onClose()
    }

    XhuDialog(
        state = dialog,
        title = "发现新版本 ${version.versionName}",
        subtitle = (if (version.forceUpdate) "必须更新 · " else "") + "完整安装包 ${version.apkSize.formatFileSize()}",
        dismissOnBackPress = canDismiss,
        dismissOnClickOutside = canDismiss,
        onDismiss = { if (canDismiss) close() },
        extraButtonText = if (version.forceUpdate) null else "忽略此版本",
        onExtraButtonClick = {
            onIgnore()
            close()
        },
        dismissButtonText = if (version.forceUpdate) "退出应用" else "稍后再说",
        onDismissButtonClick = { if (version.forceUpdate) forceExit() else close() },
        showDivider = true,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("更新内容", style = MaterialTheme.typography.titleSmall)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Text(
                    version.updateLog.ifBlank { "暂无更新说明" },
                    modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()).padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (progress.downloading) {
                if (progress.indeterminate) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(progress = { progress.progress / 100f }, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${progress.progress}%", modifier = Modifier.width(44.dp), textAlign = TextAlign.End,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            if (progress.status.isNotBlank()) {
                Text(
                    progress.status, style = MaterialTheme.typography.bodySmall,
                    color = if (progress.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                enabled = !progress.downloading,
                onClick = { onDownload(version.showPatch) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (version.showPatch) "下载增量更新（${version.patchSize.formatFileSize()}）"
                    else "立即更新（${version.apkSize.formatFileSize()}）"
                )
            }
            if (version.showPatch) {
                FilledTonalButton(
                    enabled = !progress.downloading, onClick = { onDownload(false) }, modifier = Modifier.fillMaxWidth(),
                ) { Text("下载完整安装包（${version.apkSize.formatFileSize()}）") }
            }
        }
    }
}
