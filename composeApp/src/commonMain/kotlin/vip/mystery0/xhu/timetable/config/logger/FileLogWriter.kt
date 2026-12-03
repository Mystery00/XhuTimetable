package vip.mystery0.xhu.timetable.config.logger

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import vip.mystery0.xhu.timetable.utils.asLocalDateTime
import kotlin.time.Clock

/**
 * A custom Kermit LogWriter that buffers logs in memory and writes them to a file
 * asynchronously in batches.
 *
 * This approach prevents file I/O operations from blocking the thread that calls the logger.
 */
class FileLogWriter(
    private val batchSize: Int = 100,
    private val maxDelayMs: Long = 5000L
) : LogWriter() {
    private sealed interface LogCommand {
        data class Entry(val line: String) : LogCommand
        data class Flush(val done: CompletableDeferred<Unit>?) : LogCommand
    }

    private val commandChannel = Channel<LogCommand>(Channel.UNLIMITED)
    private val fileHandler = LogFileHandler()

    private val coroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var processingJob: Job? = null

    private val dateFormatter = LocalDateTime.Format {
        year()
        char('-')
        monthNumber()
        char('-')
        day()
        char(' ')
        hour()
        char(':')
        minute()
        char(':')
        second()
    }

    init {
        fileHandler.clearOld()
        if (fileHandler.enable()) {
            start()
        }
    }

    override fun isLoggable(tag: String, severity: Severity): Boolean = fileHandler.enable()

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) {
        if (!fileHandler.enable()) return
        val fullMessage = formatLog(severity, message, tag, throwable)
        commandChannel.trySend(LogCommand.Entry(fullMessage))
    }

    private fun formatLog(
        severity: Severity,
        message: String,
        tag: String,
        throwable: Throwable?,
    ): String {
        val timestamp = Clock.System.now().asLocalDateTime().format(dateFormatter)
        val formattedMessage = "$timestamp ${severity.name.padEnd(7)} [$tag]: $message"
        return if (throwable != null) {
            "$formattedMessage\n${throwable.stackTraceToString()}"
        } else {
            formattedMessage
        }
    }

    /**
     * 触发后台写入协程立即将缓冲区内所有日志刷盘并等待完成。
     */
    suspend fun flush() {
        if (!fileHandler.enable()) return
        val deferred = CompletableDeferred<Unit>()
        if (commandChannel.trySend(LogCommand.Flush(deferred)).isSuccess) {
            withTimeoutOrNull(2000L) {
                deferred.await()
            }
        }
    }

    /**
     * 非阻塞触发刷盘（适用于 App 进入后台等同步回调场景）。
     */
    fun flushNonBlocking() {
        if (!fileHandler.enable()) return
        commandChannel.trySend(LogCommand.Flush(null))
    }

    /**
     * 崩溃钩子专用同步落盘：直接排空通道并把致命异常堆栈写入日志文件，避免进程退出前丢失。
     */
    fun writeCrashLogSync(tag: String, message: String, throwable: Throwable? = null) {
        if (!fileHandler.enable()) return
        val lines = mutableListOf<String>()
        while (true) {
            val cmd = commandChannel.tryReceive().getOrNull() ?: break
            when (cmd) {
                is LogCommand.Entry -> lines.add(cmd.line)
                is LogCommand.Flush -> cmd.done?.complete(Unit)
            }
        }
        lines.add(formatLog(Severity.Error, message, tag, throwable))
        runCatching {
            fileHandler.writeLogs(lines)
        }
    }

    private fun start() {
        processingJob = coroutineScope.launch {
            val batch = mutableListOf<String>()
            val pendingFlushes = mutableListOf<CompletableDeferred<Unit>>()
            var lastWriteTime = Clock.System.now().toEpochMilliseconds()

            while (isActive) {
                try {
                    val command = withTimeoutOrNull(maxDelayMs) {
                        commandChannel.receive()
                    }

                    val currentTime = Clock.System.now().toEpochMilliseconds()
                    var forceFlush = false

                    when (command) {
                        is LogCommand.Entry -> batch.add(command.line)
                        is LogCommand.Flush -> {
                            forceFlush = true
                            command.done?.let { pendingFlushes.add(it) }
                            // 顺带排空通道中已到达的日志，确保刷新点之前的所有记录一并落盘
                            while (true) {
                                val next = commandChannel.tryReceive().getOrNull() ?: break
                                when (next) {
                                    is LogCommand.Entry -> batch.add(next.line)
                                    is LogCommand.Flush -> next.done?.let { pendingFlushes.add(it) }
                                }
                            }
                        }
                        null -> {}
                    }

                    val shouldWrite =
                        forceFlush ||
                            batch.size >= batchSize ||
                            (currentTime - lastWriteTime >= maxDelayMs && batch.isNotEmpty())

                    if (shouldWrite) {
                        if (batch.isNotEmpty()) {
                            fileHandler.writeLogs(batch.toList())
                            batch.clear()
                        }
                        lastWriteTime = currentTime
                        if (pendingFlushes.isNotEmpty()) {
                            pendingFlushes.forEach { it.complete(Unit) }
                            pendingFlushes.clear()
                        }
                    }
                } catch (e: CancellationException) {
                    println("FileLogWriter scope cancelled. Flushing remaining logs...")
                    if (batch.isNotEmpty()) {
                        fileHandler.writeLogs(batch)
                    }
                    flushRemainingChannelLogs()
                    pendingFlushes.forEach { it.complete(Unit) }
                    pendingFlushes.clear()
                    break
                } catch (e: Exception) {
                    println("Error in FileLogWriter processing loop: $e")
                    pendingFlushes.forEach { it.complete(Unit) }
                    pendingFlushes.clear()
                }
            }
        }
    }

    fun stop() {
        coroutineScope.cancel()
    }

    private fun flushRemainingChannelLogs() {
        val remainingLogs = mutableListOf<String>()
        while (true) {
            val cmd = commandChannel.tryReceive().getOrNull() ?: break
            when (cmd) {
                is LogCommand.Entry -> remainingLogs.add(cmd.line)
                is LogCommand.Flush -> cmd.done?.complete(Unit)
            }
        }
        if (remainingLogs.isNotEmpty()) {
            fileHandler.writeLogs(remainingLogs)
        }
    }

    suspend fun prepareSendFile(): PlatformFile {
        if (!fileHandler.enable()) {
            throw RuntimeException("日志未启用，不允许此操作")
        }
        flush()
        return fileHandler.prepareSend()
    }
}