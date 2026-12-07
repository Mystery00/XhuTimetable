@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.uuid.ExperimentalUuidApi::class)

package vip.mystery0.xhu.timetable.config.logger

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.filesDir
import io.github.vinceglb.filekit.path
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.S_IFDIR
import platform.posix.S_IFMT
import platform.posix.S_IFREG
import platform.posix.S_IRWXU
import platform.posix.mkdir
import platform.posix.ENOENT
import platform.posix.errno
import platform.posix.lstat
import platform.posix.stat
import vip.mystery0.xhu.timetable.platform.ArkTsBridge
import kotlin.time.Clock
import kotlin.uuid.Uuid

private val writerLock = SynchronizedObject()
private const val MAX_BYTES = 10L * 1024 * 1024
private val logs get() = Path(FileKit.filesDir.path, "diagnostics")
private val exports get() = Path(FileKit.cacheDir.path, "diagnostic-exports")

private data class FileInfo(val type: UInt, val size: Long, val modified: Long)

private fun Path.info(): FileInfo? = memScoped {
    val value = alloc<stat>()
    if (lstat(this@info.toString(), value.ptr) != 0) {
        check(errno == ENOENT) { "无法读取诊断文件信息" }
        return@memScoped null
    }
    FileInfo(value.st_mode.toUInt() and S_IFMT.toUInt(), value.st_size, value.st_mtim.tv_sec * 1000L)
}

private fun ensureDirectory(path: Path) {
    SystemFileSystem.createDirectories(path)
    check(path.info()?.type == S_IFDIR.toUInt()) { "诊断目录不可用" }
}

private fun logFiles(dir: Path): Map<Path, FileInfo> = SystemFileSystem.list(dir)
    .filter { DiagnosticLogPolicy.isLog(it.name) }
    .mapNotNull { p -> p.info()?.takeIf { it.type == S_IFREG.toUInt() }?.let { p to it } }
    .toMap()

private fun pruneLogs() {
    val times = logFiles(logs).entries.associate { it.key.name to it.value.modified }
    DiagnosticLogPolicy.toRemove(times, Clock.System.now().toEpochMilliseconds()).forEach {
        SystemFileSystem.delete(Path(logs, it))
    }
}

private fun removeSnapshot(dir: Path) {
    if (dir.info()?.type != S_IFDIR.toUInt()) return
    logFiles(dir).keys.forEach { SystemFileSystem.delete(it) }
    SystemFileSystem.delete(dir)
}

private fun pruneExports() {
    ensureDirectory(exports)
    val now = Clock.System.now().toEpochMilliseconds()
    for (path in SystemFileSystem.list(exports)) {
        val info = path.info() ?: continue
        if (!DiagnosticLogPolicy.isExpiredExport(path.name, info.modified, now)) continue
        if (info.type == S_IFDIR.toUInt() && !path.name.endsWith(".zip")) removeSnapshot(path)
        if (info.type == S_IFREG.toUInt() && path.name.endsWith(".zip")) SystemFileSystem.delete(path)
    }
}

actual class LogFileHandler {
    actual fun enable() = true

    actual fun writeLogs(logs: List<String>) {
        if (logs.isEmpty()) return
        runCatching { synchronized(writerLock) { appendBatch(logs) } }
            .onFailure { println("Failed to persist diagnostic logs") }
    }

    private fun appendBatch(lines: List<String>) {
        ensureDirectory(logs)
        val active = Path(logs, "runtime.log")
        val bytes = lines.joinToString("\n", postfix = "\n").encodeToByteArray()
        val previous = active.info()
        if (previous != null) {
            check(previous.type == S_IFREG.toUInt()) { "运行日志文件不可用" }
            if (previous.size > 0 && previous.size + bytes.size > MAX_BYTES) {
                SystemFileSystem.atomicMove(active, Path(logs, "runtime-${Uuid.random()}.log"))
                pruneLogs()
            }
        }
        SystemFileSystem.sink(active, append = true).buffered().use { it.write(bytes) }
    }

    actual fun clearOld() {
        runCatching {
            synchronized(writerLock) {
                ensureDirectory(logs)
                pruneLogs()
                pruneExports()
            }
        }.onFailure { println("Failed to clean diagnostic files") }
    }

    actual suspend fun prepareSend(): PlatformFile = withContext(Dispatchers.IO) {
        val id = Uuid.random().toString()
        val stage = Path(exports, id)
        var created = false
        try {
            synchronized(writerLock) {
                ensureDirectory(logs)
                pruneLogs()
                pruneExports()
                check(mkdir(stage.toString(), S_IRWXU.toUInt()) == 0) { "无法创建诊断日志快照" }
                created = true
                val files = logFiles(logs).filterValues { it.size > 0 }
                check(files.isNotEmpty()) { "暂无可导出的诊断日志" }
                for ((path, info) in files) {
                    SystemFileSystem.source(path).use { source ->
                        SystemFileSystem.sink(Path(stage, path.name)).buffered().use { it.write(source, info.size) }
                    }
                }
            }
            ArkTsBridge.call("packDiagnostics", id)
            val zip = Path(exports, "log-$id.zip")
            check(zip.info()?.let { it.type == S_IFREG.toUInt() && it.size > 0 } == true) { "诊断日志压缩失败" }
            PlatformFile(zip)
        } finally {
            if (created) removeSnapshot(stage)
        }
    }
}
