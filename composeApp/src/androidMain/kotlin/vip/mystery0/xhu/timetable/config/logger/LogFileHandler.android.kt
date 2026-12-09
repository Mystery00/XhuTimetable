package vip.mystery0.xhu.timetable.config.logger

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import vip.mystery0.xhu.timetable.base.packageName
import vip.mystery0.xhu.timetable.context
import vip.mystery0.xhu.timetable.utils.now
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.GZIPOutputStream

actual class LogFileHandler {
    private val logDir: File = File(context.externalCacheDir, "log").apply {
        if (!exists()) {
            mkdirs()
        }
    }

    private var logFile: File =
        File(logDir, "${packageName()}.log").apply {
            if (!exists()) {
                createNewFile()
            }
        }

    private val dateFormatter = LocalDateTime.Format {
        year()
        monthNumber()
        day()
        hour()
        minute()
        second()
    }

    actual fun enable() = true

    private fun rotateLogFileIfNeeded() {
        if (logFile.exists() && logFile.length() > 10 * 1024 * 1024) {
            val newLogFile =
                File(logDir, "${packageName()}_${LocalDateTime.now().format(dateFormatter)}.log")
            logFile.renameTo(newLogFile)
            logFile = File(logDir, "${packageName()}.log").apply { createNewFile() }
        }
    }

    @Synchronized
    actual fun writeLogs(logs: List<String>) {
        rotateLogFileIfNeeded()
        try {
            logFile.appendText(logs.joinToString(separator = "\n") + "\n")
        } catch (e: Exception) {
            // Log to logcat if file writing fails
            android.util.Log.e("FileLogWriter", "Error writing logs to file on Android", e)
        }
    }

    actual fun clearOld() {
        val files = logDir.listFiles() ?: return
        if (files.size > 5) {
            files.sortedBy { it.lastModified() }.take(files.size - 5).forEach { it.delete() }
        }
    }

    actual suspend fun prepareSend(): PlatformFile {
        val files = logDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
        if (files.isEmpty()) throw RuntimeException("日志目录为空，操作已取消")

        val now = LocalDateTime.now()
        val time = now.format(dateFormatter)
        val tempFile = withContext(Dispatchers.IO) {
            val dir = File(context.externalCacheDir, "crash").apply {
                if (!exists()) {
                    mkdirs()
                }
            }
            val tempFile = File(dir, "log-$time.tar.gz")
            writeTarGz(files, tempFile)
            tempFile
        }
        return PlatformFile(tempFile)
    }
}

private const val TAR_BLOCK_SIZE = 512

/**
 * 将日志文件打包为标准 POSIX ustar `.tar.gz`，避免为此单独引入庞大的 commons-compress 依赖。
 */
internal fun writeTarGz(files: List<File>, outputFile: File) {
    GZIPOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { gzipOut ->
        for (file in files) {
            if (!file.isFile) continue
            val size = file.length()
            val header = buildUstarHeader(
                entryName = file.name,
                fileSize = size,
                lastModifiedSeconds = (file.lastModified() / 1000L).coerceAtLeast(0L),
            )
            gzipOut.write(header)
            file.inputStream().use { input ->
                copyExact(input, gzipOut, size)
            }
            val remainder = (size % TAR_BLOCK_SIZE).toInt()
            if (remainder != 0) {
                gzipOut.write(ByteArray(TAR_BLOCK_SIZE - remainder))
            }
        }
        // POSIX tar 规范要求以两个 512 字节全零块结束归档。
        gzipOut.write(ByteArray(TAR_BLOCK_SIZE * 2))
    }
}

private fun copyExact(input: java.io.InputStream, output: OutputStream, expectedBytes: Long) {
    val buffer = ByteArray(8192)
    var remaining = expectedBytes
    while (remaining > 0L) {
        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
        val read = input.read(buffer, 0, toRead)
        if (read <= 0) break
        output.write(buffer, 0, read)
        remaining -= read
    }
    if (remaining > 0L) {
        // 若文件在读取期间被截断，补零保持 tar header 声明的长度一致，防止归档损坏。
        val zeros = ByteArray(minOf(buffer.size.toLong(), remaining).toInt())
        while (remaining > 0L) {
            val chunk = minOf(zeros.size.toLong(), remaining).toInt()
            output.write(zeros, 0, chunk)
            remaining -= chunk
        }
    }
}

private fun buildUstarHeader(
    entryName: String,
    fileSize: Long,
    lastModifiedSeconds: Long,
): ByteArray {
    val header = ByteArray(TAR_BLOCK_SIZE)
    val nameBytes = entryName.toByteArray(Charsets.UTF_8)
    val safeNameLen = minOf(nameBytes.size, 100)
    System.arraycopy(nameBytes, 0, header, 0, safeNameLen)

    writeOctal(header, offset = 100, length = 8, value = 0x1A4L) // 0644
    writeOctal(header, offset = 108, length = 8, value = 0L) // uid
    writeOctal(header, offset = 116, length = 8, value = 0L) // gid
    writeOctal(header, offset = 124, length = 12, value = fileSize)
    writeOctal(header, offset = 136, length = 12, value = lastModifiedSeconds)

    // 计算校验和前，checksum 字段(148..155)按规范填 8 个空格。
    for (i in 148 until 156) {
        header[i] = ' '.code.toByte()
    }
    header[156] = '0'.code.toByte() // 普通文件 typeflag
    writeAscii(header, offset = 257, value = "ustar\u0000")
    writeAscii(header, offset = 263, value = "00")

    var checksum = 0L
    for (b in header) {
        checksum += (b.toInt() and 0xFF)
    }
    writeChecksum(header, checksum)
    return header
}

private fun writeAscii(buffer: ByteArray, offset: Int, value: String) {
    val bytes = value.toByteArray(Charsets.US_ASCII)
    System.arraycopy(bytes, 0, buffer, offset, bytes.size)
}

private fun writeOctal(buffer: ByteArray, offset: Int, length: Int, value: Long) {
    val digits = value.toString(8).padStart(length - 1, '0').takeLast(length - 1)
    for (i in 0 until length - 1) {
        buffer[offset + i] = digits[i].code.toByte()
    }
    buffer[offset + length - 1] = 0
}

private fun writeChecksum(buffer: ByteArray, checksum: Long) {
    val digits = checksum.toString(8).padStart(6, '0').takeLast(6)
    for (i in 0 until 6) {
        buffer[148 + i] = digits[i].code.toByte()
    }
    buffer[154] = 0
    buffer[155] = ' '.code.toByte()
}