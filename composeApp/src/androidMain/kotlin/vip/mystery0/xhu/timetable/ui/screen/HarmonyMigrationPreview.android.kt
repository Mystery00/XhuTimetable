package vip.mystery0.xhu.timetable.ui.screen

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.compose.viewmodel.koinViewModel
import vip.mystery0.xhu.timetable.config.Feature
import vip.mystery0.xhu.timetable.config.FeatureString
import vip.mystery0.xhu.timetable.config.toast.showLongToast
import vip.mystery0.xhu.timetable.config.toast.showShortToast
import vip.mystery0.xhu.timetable.feature.FeatureHub
import vip.mystery0.xhu.timetable.model.response.ClientVersion
import vip.mystery0.xhu.timetable.repository.StartRepo
import vip.mystery0.xhu.timetable.ui.component.dialog.XhuDialog
import vip.mystery0.xhu.timetable.ui.component.dialog.XhuDialogState
import vip.mystery0.xhu.timetable.ui.component.dialog.rememberXhuDialogState
import vip.mystery0.xhu.timetable.utils.HarmonyContainerDetector
import vip.mystery0.xhu.timetable.utils.HarmonyContainerResult
import vip.mystery0.xhu.timetable.utils.HarmonyMigrationAction
import vip.mystery0.xhu.timetable.utils.HarmonyMigrationPromptPolicy
import vip.mystery0.xhu.timetable.utils.HarmonyMigrationPromptStore
import vip.mystery0.xhu.timetable.utils.copyToClipboard
import vip.mystery0.xhu.timetable.viewmodel.MainViewModel

private val migrationSwitch = Feature.HARMONY_MIGRATION_PROMPT
private val migrationTarget = FeatureString.HARMONY_MIGRATION_STORE_URI
private val switchUpdates = FeatureHub.features.map { migrationSwitch.isEnabled() }.distinctUntilChanged()
private val targetUpdates = FeatureHub.features.map { migrationTarget.getValue() }.distinctUntilChanged()

// 不预查处理应用：真机上的 store:// 可由容器桥接给宿主，即使包管理器看不到它。
private fun openAppGallery(context: Context, diagnostic: Boolean = false) {
    val uri = HarmonyMigrationPromptPolicy.storeUri(migrationTarget.getValue())
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (diagnostic) showShortToast("已调用 $uri")
    } catch (_: Exception) {
        val copied = runCatching { copyToClipboard("西瓜课表") }.isSuccess
        val prefix = if (copied) "已复制「西瓜课表」" else "无法打开链接或复制名称"
        showLongToast("$prefix，请前往桌面华为应用市场搜索下载")
    }
}

@Composable
private fun containerReport(): HarmonyContainerResult? {
    val context = LocalContext.current.applicationContext
    val result by produceState<HarmonyContainerResult?>(null, context) {
        value = withContext(Dispatchers.IO) { HarmonyContainerDetector.detect(context) }
    }
    return result
}

@Composable
internal actual fun HarmonyMigrationPromptHost() {
    val likely = containerReport()?.isLikelyHarmonyContainer == true
    if (!likely) return
    val enabled by switchUpdates.collectAsState(initial = migrationSwitch.isEnabled())
    val user by koinViewModel<MainViewModel>().mainUser.collectAsState()
    val loggedIn = user != null
    // 与更新弹窗共用重放流；进程直接恢复到首页时，初始化页可能没有发出版本结果。
    val version by StartRepo.version.collectAsState(initial = StartRepo.version.replayCache.lastOrNull())
    val updatePending = version != null && version != ClientVersion.EMPTY
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val focused = LocalWindowInfo.current.isWindowFocused
    val dialog = rememberXhuDialogState()
    LaunchedEffect(enabled, loggedIn, version, lifecycle, focused) {
        if (!enabled || !loggedIn || updatePending) dialog.hide()
        if (!loggedIn) return@LaunchedEffect
        HarmonyMigrationPromptStore.load()
        HarmonyMigrationPromptStore.enter(likely, System.currentTimeMillis())
        val busy = updatePending || lifecycle != Lifecycle.State.RESUMED || !focused
        if (enabled && !busy && version == null) delay(1_000) // 让启动弹窗优先，不无限等待未发出的更新结果。
        if (HarmonyMigrationPromptStore.claim(likely, enabled, loggedIn, busy, System.currentTimeMillis())) dialog.show()
    }
    if (enabled && loggedIn && !updatePending) {
        HarmonyMigrationDialog(dialog, onAction = HarmonyMigrationPromptStore::recordAction)
    }
}

@Composable
private fun HarmonyMigrationDialog(state: XhuDialogState, onAction: (HarmonyMigrationAction) -> Unit) {
    val context = LocalContext.current
    fun finish(action: HarmonyMigrationAction) {
        if (!state.visible) return
        state.hide()
        onAction(action)
        if (action == HarmonyMigrationAction.GO_STORE) openAppGallery(context)
    }
    XhuDialog(
        state = state, title = "发现鸿蒙原生版西瓜课表", dismissButtonText = null,
        onDismiss = { finish(HarmonyMigrationAction.DISMISSED) },
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "检测到你正在鸿蒙兼容环境中使用西瓜课表。纯血鸿蒙原生版已上线，启动与滑动更流畅，桌面卡片和上课提醒也更稳定。",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text("使用同一学号登录，即可自动同步云端课表、自定义课程与事项。", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { finish(HarmonyMigrationAction.GO_STORE) }, modifier = Modifier.fillMaxWidth()) { Text("去华为应用市场下载") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { finish(HarmonyMigrationAction.NEVER_ASK) }) {
                    Text("不再提示", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalButton(onClick = { finish(HarmonyMigrationAction.LATER) }) { Text("稍后再说") }
            }
        }
    }
}

@Composable
internal fun HarmonyContainerDiagnostics() {
    val context = LocalContext.current
    val result = containerReport()
    val diagnostics = rememberXhuDialogState()
    val preview = rememberXhuDialogState()
    Column(
        Modifier.fillMaxWidth().clickable(onClick = diagnostics::show).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("卓易通环境诊断", style = MaterialTheme.typography.titleMedium)
        Text(result?.summary() ?: "正在读取本机环境…", style = MaterialTheme.typography.bodyMedium)
    }
    if (diagnostics.visible && !preview.visible) {
        val enabled by switchUpdates.collectAsState(initial = migrationSwitch.isEnabled())
        val rawUri by targetUpdates.collectAsState(initial = migrationTarget.getValue())
        val saved by HarmonyMigrationPromptStore.state.collectAsState()
        LaunchedEffect(Unit) { HarmonyMigrationPromptStore.load() }
        val report = buildString {
            appendLine(result?.report() ?: "正在读取本机环境…")
            appendLine("\n[FeatureHub]")
            appendLine("${migrationSwitch.key}=$enabled")
            appendLine("${migrationTarget.key}=$rawUri")
            appendLine("生效地址=${HarmonyMigrationPromptPolicy.storeUri(rawUri)}")
            appendLine("\n[自动引导频控]")
            val state = saved
            if (state == null) append("读取中…") else {
                appendLine("launchCount=${state.launchCount}，firstSeenMillis=${state.firstSeenMillis}")
                appendLine("shownCount=${state.shownCount}，lastShownMillis=${state.lastShownMillis}")
                append("lastAction=${state.lastAction}，neverAsk=${state.neverAsk}")
            }
        }
        XhuDialog(
            state = diagnostics, title = "卓易通环境诊断", dismissButtonText = "关闭",
            confirmButtonText = "复制全部信息", confirmEnabled = result != null && saved != null,
            onConfirmButtonClick = {
                val copied = runCatching { copyToClipboard(report) }.isSuccess
                showShortToast(if (copied) "已复制完整诊断信息" else "复制失败")
            }, showDivider = true,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(report, style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onClick = preview::show) { Text("预览引导弹窗") }
                OutlinedButton(onClick = { openAppGallery(context, diagnostic = true) }) { Text("测试 store:// 跳转") }
                OutlinedButton(enabled = saved != null, onClick = {
                    HarmonyMigrationPromptStore.reset()
                    showShortToast("已重置引导状态；下次冷启动重新计数")
                }) { Text("重置引导状态") }
            }
        }
    }
    HarmonyMigrationDialog(preview, onAction = {})
}
