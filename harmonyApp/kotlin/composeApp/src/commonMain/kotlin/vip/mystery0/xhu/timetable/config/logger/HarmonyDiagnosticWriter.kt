package vip.mystery0.xhu.timetable.config.logger

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity

// 共享网络层的调试明细可能包含注册 ID、会话令牌和加密口令。鸿蒙在写入系统或诊断日志前过滤整条记录。
private val privateNetworkDetails = listOf(
    "request body: ", "response body: ", "signKey: ", "sign string: ", "sign: ", "decode error message failed, body: ",
)

internal class HarmonyDiagnosticWriter(private val delegate: LogWriter) : LogWriter() {
    override fun isLoggable(tag: String, severity: Severity) = delegate.isLoggable(tag, severity)

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        if (privateNetworkDetails.any { message.startsWith(it) }) return
        delegate.log(severity, message, tag, throwable)
    }
}
