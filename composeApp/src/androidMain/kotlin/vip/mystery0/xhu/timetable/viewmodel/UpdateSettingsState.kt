package vip.mystery0.xhu.timetable.viewmodel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import vip.mystery0.xhu.timetable.model.entity.VersionChannel
import vip.mystery0.xhu.timetable.module.desc
import vip.mystery0.xhu.timetable.repository.CheckVersionResult

internal data class UpdateCheckStatus(val checking: Boolean = false, val hint: String? = null, val forceBeta: Boolean = false)

internal class UpdateSettingsState(
    private val request: suspend (forceBeta: Boolean) -> CheckVersionResult,
    private val saveChannel: suspend (VersionChannel) -> Unit,
    private val notify: (String) -> Unit,
) {
    private val operation = Mutex()
    private val _status = MutableStateFlow(UpdateCheckStatus())
    val status = _status.asStateFlow()
    private val _channel = MutableStateFlow<VersionChannel?>(null)
    val channel = _channel.asStateFlow()

    suspend fun loadChannel(read: suspend () -> VersionChannel) {
        _channel.value = read()
    }

    suspend fun check(forceBeta: Boolean) = runCheck(forceBeta, null)

    suspend fun changeChannel(channel: VersionChannel) {
        if (_channel.value == null || _channel.value == channel) return
        runCheck(forceBeta = false, newChannel = channel)
    }

    private suspend fun runCheck(forceBeta: Boolean, newChannel: VersionChannel?) {
        if (!operation.tryLock()) return
        try {
            _status.value = UpdateCheckStatus(checking = true, hint = "正在检查更新…")
            if (newChannel != null) {
                try {
                    saveChannel(newChannel)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val hint = "切换更新渠道失败：${e.desc()}"
                    _status.value = UpdateCheckStatus(hint = hint, forceBeta = forceBeta)
                    notify(hint)
                    return
                }
                _channel.value = newChannel
                notify("已切换至${newChannel.title}")
            }
            val hint = when (val result = request(forceBeta)) {
                is CheckVersionResult.Found -> "发现新版本 ${result.version.versionName}"
                CheckVersionResult.UpToDate -> "当前已是最新版本"
                CheckVersionResult.Offline -> "网络未连接，请检查网络后重试"
                CheckVersionResult.Disabled -> "当前渠道不支持应用内更新"
                is CheckVersionResult.Failed -> "检查更新失败：${result.message}"
            }
            _status.value = UpdateCheckStatus(hint = hint, forceBeta = forceBeta)
            notify(hint)
        } finally {
            if (_status.value.checking) _status.value = UpdateCheckStatus()
            operation.unlock()
        }
    }
}
