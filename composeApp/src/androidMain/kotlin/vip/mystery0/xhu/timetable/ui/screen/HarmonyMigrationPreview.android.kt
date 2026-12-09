package vip.mystery0.xhu.timetable.ui.screen

import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vip.mystery0.xhu.timetable.config.toast.showLongToast
import vip.mystery0.xhu.timetable.config.toast.showShortToast
import vip.mystery0.xhu.timetable.ui.component.dialog.XhuDialog
import vip.mystery0.xhu.timetable.ui.component.dialog.XhuDialogState
import vip.mystery0.xhu.timetable.ui.component.dialog.rememberXhuDialogState
import vip.mystery0.xhu.timetable.utils.HarmonyContainerDetector
import vip.mystery0.xhu.timetable.utils.HarmonyContainerResult
import vip.mystery0.xhu.timetable.utils.copyToClipboard

private const val WEB_URL = "https://appgallery.huawei.com/app/detail?id=vip.mystery0.xhu.timetable.hw"
private const val MARKET_URI = "appmarket://details?id=vip.mystery0.xhu.timetable.hw"

// 不预查 resolveActivity：容器可能接管 ACTION_VIEW，且包可见性可能影响预查结果。
private fun openLink(context: Context, link: String): Result<Unit> = runCatching {
    context.startActivity(Intent(Intent.ACTION_VIEW, link.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun openAppGallery(context: Context) {
    if (openLink(context, WEB_URL).isSuccess || openLink(context, MARKET_URI).isSuccess) return
    val copied = runCatching { copyToClipboard("西瓜课表") }.isSuccess
    val prefix = if (copied) "已复制「西瓜课表」" else "未能打开链接或复制名称"
    showLongToast("$prefix，请前往华为应用市场搜索「西瓜课表」")
}

@Composable
internal actual fun HarmonyMigrationPreviewButton() {
    val state = rememberXhuDialogState()
    FilledTonalButton(onClick = state::show, modifier = Modifier.padding(start = 4.dp)) {
        Text("鸿蒙版", style = MaterialTheme.typography.labelLarge)
    }
    HarmonyMigrationDialog(state)
}

@Composable
private fun HarmonyMigrationDialog(state: XhuDialogState) {
    val context = LocalContext.current
    XhuDialog(state = state, title = "发现鸿蒙原生版西瓜课表", dismissButtonText = null) {
        // 主操作独占一行，避免小屏或大字号下三个按钮互相挤压。
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "检测到你正在鸿蒙兼容环境中使用西瓜课表。纯血鸿蒙原生版已上线，启动与滑动更流畅，桌面卡片和上课提醒也更稳定。",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text("使用同一学号登录，即可自动同步云端课表、自定义课程与事项。", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { state.hide(); openAppGallery(context) }, modifier = Modifier.fillMaxWidth()) {
                Text("去华为应用市场下载")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { state.hide(); showShortToast("本次预览已关闭，仍可手动打开") }) {
                    Text("不再提示", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalButton(onClick = state::hide) { Text("稍后再说") }
            }
        }
    }
}

@Composable
internal fun HarmonyContainerDiagnostics() {
    val context = LocalContext.current
    val result by produceState<HarmonyContainerResult?>(null, context) {
        value = withContext(Dispatchers.IO) { HarmonyContainerDetector.detect(context) }
    }
    val diagnostics = rememberXhuDialogState()
    val preview = rememberXhuDialogState()
    var webResult by rememberSaveable { mutableStateOf("") }
    var marketResult by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().clickable(onClick = diagnostics::show).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("卓易通环境诊断", style = MaterialTheme.typography.titleMedium)
        Text(result?.summary() ?: "正在读取本机环境…", style = MaterialTheme.typography.bodyMedium)
    }
    if (diagnostics.visible && !preview.visible) {
        val report = result?.report()
        fun testLink(link: String): String {
            val message = openLink(context, link).fold(
                onSuccess = { "已调用 $link" },
                onFailure = { "调用失败：${it.javaClass.simpleName} ${it.localizedMessage.orEmpty()}" },
            )
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            return message
        }
        XhuDialog(
            state = diagnostics,
            title = "卓易通环境诊断",
            dismissButtonText = "关闭",
            confirmButtonText = "复制全部信息",
            confirmEnabled = report != null,
            onConfirmButtonClick = {
                report?.let {
                    val copied = runCatching { copyToClipboard(it) }.isSuccess
                    showShortToast(if (copied) "已复制完整诊断信息" else "复制失败")
                }
            },
            showDivider = true,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(report ?: "正在读取本机环境…", style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onClick = preview::show) { Text("预览引导弹窗") }
                OutlinedButton(onClick = { webResult = testLink(WEB_URL) }) { Text("测试网页链接跳转") }
                if (webResult.isNotEmpty()) Text(webResult, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { marketResult = testLink(MARKET_URI) }) { Text("测试 appmarket:// 跳转") }
                if (marketResult.isNotEmpty()) Text(marketResult, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    HarmonyMigrationDialog(preview)
}
