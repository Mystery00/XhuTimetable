package vip.mystery0.xhu.timetable.nativeui

import io.github.vinceglb.filekit.path
import kotlinx.cinterop.*
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.SerializationException
import platform.posix.*
import vip.mystery0.xhu.timetable.config.externalDocumentsDir
import vip.mystery0.xhu.timetable.config.store.*
import vip.mystery0.xhu.timetable.model.response.SchoolCalendarResponse
import vip.mystery0.xhu.timetable.platform.ArkTsBridge
import vip.mystery0.xhu.timetable.repository.SchoolCalendarRepo
import vip.mystery0.xhu.timetable.utils.isOnline
import vip.mystery0.xhu.timetable.utils.sha256
import kotlin.uuid.Uuid

internal object NativeSchoolCalendar {
    private const val OFFLINE_MISS = "当前离线，此校区的校历尚未缓存，请联网打开后重试"
    private class Writer(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val writers = mutableMapOf<String, Writer>()
    private val writersLock = SynchronizedObject()

    // 同一张校历的展示与分享合用一次写入，其他校区独立下载。取消等待也会归还引用。
    private suspend fun withWriter(key: String, block: suspend () -> String): String {
        val writer = synchronized(writersLock) { writers.getOrPut(key) { Writer() }.also { it.users++ } }
        try {
            return writer.mutex.withLock { block() }
        } finally {
            synchronized(writersLock) { if (--writer.users == 0) writers.remove(key) }
        }
    }

    private suspend fun catalogKey() = "schoolCalendarList-" + UserStore.mainUser().studentId.sha256()

    private fun saved(key: String): List<SchoolCalendarResponse> {
        val json = Store.CacheStore.getConfiguration(key, "")
        if (json.isEmpty()) return emptyList()
        return try {
            nativeJson.decodeFromString<List<SchoolCalendarResponse>>(json).filter { SchoolCalendarCacheKey.accepts(it.imageUrl) }
        } catch (_: SerializationException) { emptyList() }
    }

    private suspend fun refresh(key: String): List<SchoolCalendarResponse> {
        val items = try {
            SchoolCalendarRepo.getList().filter { SchoolCalendarCacheKey.accepts(it.imageUrl) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw IllegalStateException(if (isOnline()) "无法获取校区清单，请检查网络后重试" else OFFLINE_MISS, failure)
        }
        Store.CacheStore.setConfiguration(key, nativeJson.encodeToString(items))
        return items
    }

    suspend fun list() = withContext(Dispatchers.IO) {
        val key = catalogKey()
        val entries = if (isOnline()) {
            try { refresh(key) } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { saved(key).ifEmpty { throw failure } }
        } else saved(key).ifEmpty { error("当前离线，尚无已保存的校区清单，请联网打开校历") }
        listResult("校历", entries.map {
            val file = cached(SchoolCalendarCacheKey.from(it.imageUrl, String::sha256))
            val image = file?.toString() ?: if (isOnline()) it.imageUrl else ""
            displayItem(id = it.area, title = it.area, image = image, url = it.imageUrl)
        })
    }

    private data class Entry(val type: UInt, val size: Long)
    private fun entry(path: Path): Entry? = memScoped {
        val info = alloc<stat>()
        if (lstat(path.toString(), info.ptr) != 0) {
            check(errno == ENOENT) { "无法检查校历缓存" }
            return@memScoped null
        }
        Entry(info.st_mode.toUInt() and S_IFMT.toUInt(), info.st_size)
    }

    // 只从私有根目录拼接受管组件，每级先检查类型，绝不沿符号链接访问缓存。
    private fun target(key: SchoolCalendarCacheKey, create: Boolean): Path? {
        var dir = Path(externalDocumentsDir.path)
        check(entry(dir)?.type == S_IFDIR.toUInt()) { "校历缓存目录不可用" }
        for (component in listOf("Pictures", "school-calendar", key.directory)) {
            dir = Path(dir, component)
            if (entry(dir) == null) {
                if (!create) return null
                SystemFileSystem.createDirectories(dir)
            }
            if (entry(dir)?.type != S_IFDIR.toUInt()) {
                check(!create) { "校历缓存目录不可用" }
                return null
            }
        }
        return Path(dir, key.filename)
    }

    private suspend fun valid(file: Path): Boolean {
        val info = entry(file) ?: return false
        return info.type == S_IFREG.toUInt() && info.size in 1..25L * 1024 * 1024 &&
            ArkTsBridge.call("validateSchoolCalendarImage", file.toString()) == "true"
    }

    private suspend fun cached(key: SchoolCalendarCacheKey): Path? {
        val file = target(key, create = false) ?: return null
        if (valid(file)) return file
        val oldName = key.legacyFilename ?: return null
        return Path(checkNotNull(file.parent), oldName).takeIf { valid(it) }
    }

    suspend fun image(url: String): String = withContext(Dispatchers.IO) {
        val key = SchoolCalendarCacheKey.from(url, String::sha256)
        cached(key)?.let { return@withContext it.toString() }
        check(isOnline()) { OFFLINE_MISS }
        withWriter(key.directory) {
            cached(key)?.let { return@withWriter it.toString() }
            check(isOnline()) { OFFLINE_MISS }
            val account = catalogKey()
            require(saved(account).any { it.imageUrl == url } || refresh(account).any { it.imageUrl == url }) {
                "校历图片不在校区清单中，请刷新后重试"
            }
            val bytes = try {
                NativeSettings.downloadImage(url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                throw IllegalStateException(if (isOnline()) "无法下载此校区的校历，请检查网络后重试" else OFFLINE_MISS, failure)
            }
            val dest = checkNotNull(target(key, create = true))
            val existing = entry(dest)
            check(existing == null || existing.type == S_IFREG.toUInt()) { "校历缓存不是普通文件" }
            val temp = Path(checkNotNull(dest.parent), ".${Uuid.random()}.part")
            check(entry(temp) == null) { "校历缓存临时文件不可用" }
            try {
                SystemFileSystem.sink(temp).buffered().use { it.write(bytes) }
                check(valid(temp)) { "下载的校历图片无效，请重试" }
                SystemFileSystem.atomicMove(temp, dest)
                dest.toString()
            } finally {
                SystemFileSystem.delete(temp, mustExist = false)
            }
        }
    }
}
