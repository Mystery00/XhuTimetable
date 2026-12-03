package vip.mystery0.xhu.timetable.config.logger

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSFileCoordinator
import platform.Foundation.NSFileCoordinatorReadingForUploading
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970
import platform.posix.fclose
import platform.posix.fflush
import platform.posix.fopen
import platform.posix.fwrite
import vip.mystery0.xhu.timetable.base.packageName
import vip.mystery0.xhu.timetable.utils.now

@OptIn(ExperimentalForeignApi::class)
actual class LogFileHandler {
    private val lock = NSLock()
    private val maxFileSizeBytes = 10L * 1024L * 1024L
    private val maxRetainedLogFiles = 5

    private val dateFormatter = LocalDateTime.Format {
        year()
        monthNumber()
        day()
        hour()
        minute()
        second()
    }

    private val baseCachesDir: String by lazy {
        (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
            .firstOrNull() as? String)
            ?: NSTemporaryDirectory().trimEnd('/')
    }

    private val logDirPath: String by lazy {
        "$baseCachesDir/log".also { ensureDirectory(it) }
    }

    private val exportDirPath: String by lazy {
        "$baseCachesDir/crash".also { ensureDirectory(it) }
    }

    private val activeLogFilePath: String by lazy {
        "$logDirPath/${packageName()}.log"
    }

    actual fun enable() = true

    actual fun writeLogs(logs: List<String>) {
        if (logs.isEmpty()) return
        lock.lock()
        try {
            ensureDirectory(logDirPath)
            rotateLogFileIfNeeded()
            val bytes = (logs.joinToString(separator = "\n") + "\n").encodeToByteArray()
            val fp = fopen(activeLogFilePath, "ab") ?: return
            try {
                bytes.usePinned { pinned ->
                    fwrite(pinned.addressOf(0), 1uL, bytes.size.toULong(), fp)
                }
                fflush(fp)
            } finally {
                fclose(fp)
            }
        } catch (e: Throwable) {
            println("FileLogWriter: Error writing logs to file on iOS: ${e.message}")
        } finally {
            lock.unlock()
        }
    }

    actual fun clearOld() {
        lock.lock()
        try {
            val fileManager = NSFileManager.defaultManager
            val logFiles = listLogFiles(fileManager)
            if (logFiles.size > maxRetainedLogFiles) {
                logFiles
                    .sortedBy { modificationTime(fileManager, it) }
                    .take(logFiles.size - maxRetainedLogFiles)
                    .forEach { path ->
                        fileManager.removeItemAtPath(path, null)
                    }
            }
            // 清理历史上残留的导出 zip 包
            cleanOldExportFiles(fileManager)
        } catch (e: Throwable) {
            println("FileLogWriter: Error clearing old logs on iOS: ${e.message}")
        } finally {
            lock.unlock()
        }
    }

    actual suspend fun prepareSend(): PlatformFile = withContext(Dispatchers.IO) {
        val time = LocalDateTime.now().format(dateFormatter)
        val fileManager = NSFileManager.defaultManager
        val stagingDirPath = "$exportDirPath/log-$time"
        val destZipPath = "$exportDirPath/log-$time.zip"

        // 在锁内快照拷贝当前 .log 文件到独立暂存目录，避免打包期间与后台写入并发冲突
        val copiedCount = lock.run {
            lock()
            try {
                ensureDirectory(exportDirPath)
                cleanOldExportFiles(fileManager)
                if (fileManager.fileExistsAtPath(stagingDirPath)) {
                    fileManager.removeItemAtPath(stagingDirPath, null)
                }
                ensureDirectory(stagingDirPath)
                val logFiles = listLogFiles(fileManager)
                var count = 0
                for (srcPath in logFiles) {
                    val fileName = srcPath.substringAfterLast('/')
                    val dstPath = "$stagingDirPath/$fileName"
                    if (fileManager.copyItemAtPath(srcPath, dstPath, null)) {
                        count++
                    }
                }
                count
            } finally {
                lock.unlock()
            }
        }

        if (copiedCount == 0) {
            fileManager.removeItemAtPath(stagingDirPath, null)
            throw RuntimeException("日志目录为空，操作已取消")
        }

        try {
            if (fileManager.fileExistsAtPath(destZipPath)) {
                fileManager.removeItemAtPath(destZipPath, null)
            }
            val stagingUrl = NSURL.fileURLWithPath(stagingDirPath, true)
            val destZipUrl = NSURL.fileURLWithPath(destZipPath, false)
            var copySuccess = false
            var failureReason: String? = null

            memScoped {
                val coordinatorError = alloc<ObjCObjectVar<NSError?>>()
                val coordinator = NSFileCoordinator(null)
                coordinator.coordinateReadingItemAtURL(
                    stagingUrl,
                    NSFileCoordinatorReadingForUploading,
                    coordinatorError.ptr,
                ) { zippedUrl ->
                    if (zippedUrl == null) {
                        failureReason = "系统未生成日志压缩包"
                        return@coordinateReadingItemAtURL
                    }
                    val copyError = alloc<ObjCObjectVar<NSError?>>()
                    val copied = fileManager.copyItemAtURL(
                        srcURL = zippedUrl,
                        toURL = destZipUrl,
                        error = copyError.ptr,
                    )
                    if (copied) {
                        copySuccess = true
                    } else {
                        failureReason = copyError.value?.localizedDescription ?: "复制日志压缩包失败"
                    }
                }
                if (!copySuccess && failureReason == null) {
                    failureReason = coordinatorError.value?.localizedDescription ?: "打包诊断日志失败"
                }
            }

            if (!copySuccess) {
                throw RuntimeException(failureReason ?: "打包诊断日志失败")
            }
            PlatformFile(destZipPath)
        } finally {
            fileManager.removeItemAtPath(stagingDirPath, null)
        }
    }

    private fun rotateLogFileIfNeeded() {
        val fileManager = NSFileManager.defaultManager
        if (!fileManager.fileExistsAtPath(activeLogFilePath)) return
        val attrs = fileManager.attributesOfItemAtPath(activeLogFilePath, null)
        val size = (attrs?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
        if (size > maxFileSizeBytes) {
            val rotatedPath = "$logDirPath/${packageName()}_${LocalDateTime.now().format(dateFormatter)}.log"
            fileManager.moveItemAtPath(activeLogFilePath, rotatedPath, null)
        }
    }

    private fun listLogFiles(fileManager: NSFileManager): List<String> {
        ensureDirectory(logDirPath)
        val entries = fileManager.contentsOfDirectoryAtPath(logDirPath, null) ?: return emptyList()
        return entries
            .mapNotNull { it as? String }
            .filter { it.endsWith(".log") && !it.startsWith(".") }
            .map { "$logDirPath/$it" }
    }

    private fun cleanOldExportFiles(fileManager: NSFileManager) {
        if (!fileManager.fileExistsAtPath(exportDirPath)) return
        val entries = fileManager.contentsOfDirectoryAtPath(exportDirPath, null) ?: return
        entries
            .mapNotNull { it as? String }
            .filter { it.startsWith("log-") }
            .forEach { name ->
                fileManager.removeItemAtPath("$exportDirPath/$name", null)
            }
    }

    private fun modificationTime(fileManager: NSFileManager, path: String): Double {
        val attrs = fileManager.attributesOfItemAtPath(path, null)
        val date = attrs?.get(NSFileModificationDate) as? NSDate
        return date?.timeIntervalSince1970 ?: 0.0
    }

    private fun ensureDirectory(path: String) {
        val fileManager = NSFileManager.defaultManager
        if (!fileManager.fileExistsAtPath(path)) {
            fileManager.createDirectoryAtPath(path, true, null, null)
        }
    }
}
