package vip.mystery0.xhu.timetable.config.logger

import vip.mystery0.xhu.timetable.base.appVersionCode
import vip.mystery0.xhu.timetable.base.appVersionName
import vip.mystery0.xhu.timetable.base.deviceModel
import vip.mystery0.xhu.timetable.base.systemVersion
import vip.mystery0.xhu.timetable.fileLogWriter
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.setUnhandledExceptionHook
import kotlin.native.terminateWithUnhandledException

/**
 * 安装 Kotlin/Native 未捕获异常钩子：崩溃前先同步写入诊断日志文件，再按默认机制终止进程。
 */
@OptIn(ExperimentalNativeApi::class)
fun installIosCrashHandler() {
    setUnhandledExceptionHook { throwable ->
        recordCrashToLogFile(
            source = "KotlinUnhandledException",
            summary = "${throwable::class.qualifiedName ?: throwable::class.simpleName}: ${throwable.message}",
            throwable = throwable,
        )
        terminateWithUnhandledException(throwable)
    }
}

/**
 * 供 iOS Swift 侧 NSSetUncaughtExceptionHandler 调用，将未捕获的 Objective-C NSException 写入诊断日志。
 */
fun recordNativeCrash(name: String, reason: String?, callStack: List<String>) {
    val detail = buildString {
        appendLine("NSException: $name")
        if (!reason.isNullOrBlank()) {
            appendLine("Reason: $reason")
        }
        if (callStack.isNotEmpty()) {
            appendLine("CallStack:")
            callStack.forEach { appendLine("  $it") }
        }
    }
    recordCrashToLogFile(
        source = "ObjCUncaughtException",
        summary = detail,
        throwable = null,
    )
}

/**
 * 供 iOS 进入后台时调用，将缓冲区中的运行日志尽快刷盘。
 */
fun flushDiagnosticLogs() {
    fileLogWriter.flushNonBlocking()
}

private fun recordCrashToLogFile(
    source: String,
    summary: String,
    throwable: Throwable?,
) {
    val header = buildString {
        appendLine("=== FATAL CRASH ($source) ===")
        appendLine("App: ${appVersionName()} (${appVersionCode()})")
        appendLine("Device: ${deviceModel()} / ${systemVersion()}")
        append(summary)
    }
    fileLogWriter.writeCrashLogSync(
        tag = "CrashHandler",
        message = header,
        throwable = throwable,
    )
}
