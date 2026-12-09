package vip.mystery0.xhu.timetable.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.koin.compose.viewmodel.koinViewModel
import vip.mystery0.xhu.timetable.enableUpdateCheck
import vip.mystery0.xhu.timetable.model.response.ClientVersion
import vip.mystery0.xhu.timetable.repository.StartRepo
import vip.mystery0.xhu.timetable.viewmodel.CheckUpdateVewModel

@Composable
actual fun ShowUpdateDialog() {
    if (!enableUpdateCheck) return
    // 导航转场期间两个页面可能同时存在，只有已恢复的栈顶页面承载弹窗。
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    if (lifecycle != Lifecycle.State.RESUMED) return

    val version by StartRepo.version.collectAsState(initial = StartRepo.version.replayCache.lastOrNull())
    val update = version?.takeUnless { it == ClientVersion.EMPTY } ?: return
    val viewModel = koinViewModel<CheckUpdateVewModel>()
    CheckUpdate(
        version = update,
        onDownload = { patch -> viewModel.download(update, patch) },
        onIgnore = { viewModel.ignoreVersion(update) },
        onClose = { StartRepo.version.tryEmit(ClientVersion.EMPTY) },
    )
}
