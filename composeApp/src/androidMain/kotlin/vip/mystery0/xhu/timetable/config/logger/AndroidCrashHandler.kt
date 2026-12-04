package vip.mystery0.xhu.timetable.config.logger

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import vip.mystery0.xhu.timetable.base.appVersionCode
import vip.mystery0.xhu.timetable.base.appVersionName
import vip.mystery0.xhu.timetable.base.deviceModel
import vip.mystery0.xhu.timetable.base.systemVersion
import vip.mystery0.xhu.timetable.fileLogWriter
import java.util.concurrent.atomic.AtomicBoolean

private val crashHandlerInstalled = AtomicBoolean(false)

/**
 * 安装 Android 未捕获异常钩子：主线程或工作线程崩溃前先将缓冲日志和致命堆栈同步落盘，再交还默认处理器。
 */
fun installAndroidCrashHandler() {
    if (!crashHandlerInstalled.compareAndSet(false, true)) return
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        try {
            recordAndroidCrashToLogFile(thread, throwable)
        } catch (_: Throwable) {
            // 崩溃兜底逻辑不可抛出二次异常
        } finally {
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}

/**
 * 同步触发日志刷盘（带短超时，避免异常退出路径阻塞）。
 */
fun flushDiagnosticLogsSync(timeoutMs: Long = 1000L) {
    runCatching {
        runBlocking {
            withTimeoutOrNull(timeoutMs) {
                fileLogWriter.flush()
            }
        }
    }
}

private fun recordAndroidCrashToLogFile(
    thread: Thread,
    throwable: Throwable,
) {
    // 先尝试将后台协程内存中已缓冲的日志落盘，尽量保留崩溃前上下文
    flushDiagnosticLogsSync()
    val header = buildString {
        appendLine("=== FATAL CRASH (AndroidUncaughtException) ===")
        appendLine("Thread: ${thread.name}")
        appendLine("App: ${appVersionName()} (${appVersionCode()})")
        appendLine("Device: ${deviceModel()} / ${systemVersion()}")
        append("${throwable::class.qualifiedName ?: throwable::class.simpleName}: ${throwable.message}")
    }
    fileLogWriter.writeCrashLogSync(
        tag = "CrashHandler",
        message = header,
        throwable = throwable,
    )
}
