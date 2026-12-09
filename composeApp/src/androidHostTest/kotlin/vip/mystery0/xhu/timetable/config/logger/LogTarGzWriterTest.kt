package vip.mystery0.xhu.timetable.config.logger

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogTarGzWriterTest {
    @Test
    fun `writeTarGz produces valid ustar tar gz archive with matching entries and checksums`() {
        val tempDir = Files.createTempDirectory("log-tar-gz-test").toFile()
        try {
            val file1 = File(tempDir, "app.log").apply {
                writeText("line1\nline2\n")
            }
            val file2 = File(tempDir, "app_20261210.log").apply {
                writeText("A".repeat(1200))
            }
            val emptyFile = File(tempDir, "empty.log").apply {
                writeText("")
            }
            val outFile = File(tempDir, "logs.tar.gz")

            writeTarGz(listOf(file1, file2, emptyFile), outFile)
            assertTrue(outFile.exists() && outFile.length() > 0)

            val tarBytes = GZIPInputStream(outFile.inputStream()).use { it.readBytes() }
            assertEquals(0, tarBytes.size % 512)

            val extracted = LinkedHashMap<String, String>()
            val input = ByteArrayInputStream(tarBytes)
            val header = ByteArray(512)
            while (input.read(header) == 512) {
                if (header.all { it == 0.toByte() }) {
                    break
                }
                // 校验 ustar magic 与 header checksum
                val magic = header.copyOfRange(257, 262).toString(Charsets.US_ASCII)
                assertEquals("ustar", magic)
                val storedChecksum = header.copyOfRange(148, 154)
                    .toString(Charsets.US_ASCII)
                    .trim('\u0000', ' ')
                    .toLong(8)
                var computedChecksum = 0L
                for (i in 0 until 512) {
                    val value = if (i in 148 until 156) ' '.code else (header[i].toInt() and 0xFF)
                    computedChecksum += value
                }
                assertEquals(storedChecksum, computedChecksum)

                val name = header.copyOfRange(0, 100)
                    .takeWhile { it != 0.toByte() }
                    .toByteArray()
                    .toString(Charsets.UTF_8)
                val size = header.copyOfRange(124, 136)
                    .toString(Charsets.US_ASCII)
                    .trim('\u0000', ' ')
                    .toLong(8)
                val data = ByteArray(size.toInt())
                var readTotal = 0
                while (readTotal < data.size) {
                    val read = input.read(data, readTotal, data.size - readTotal)
                    if (read <= 0) break
                    readTotal += read
                }
                assertEquals(data.size, readTotal)
                val padding = ((512 - (size % 512)) % 512).toInt()
                if (padding > 0) {
                    input.skip(padding.toLong())
                }
                extracted[name] = data.toString(Charsets.UTF_8)
            }

            assertEquals(
                mapOf(
                    "app.log" to "line1\nline2\n",
                    "app_20261210.log" to "A".repeat(1200),
                    "empty.log" to "",
                ),
                extracted,
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
