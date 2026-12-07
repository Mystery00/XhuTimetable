package vip.mystery0.xhu.timetable.nativeui

import co.touchlab.kermit.Logger
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.path
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.posix.*
import vip.mystery0.xhu.timetable.config.externalDocumentsDir
import vip.mystery0.xhu.timetable.config.store.GlobalConfigStore
import vip.mystery0.xhu.timetable.ui.theme.ProfileImages
import kotlin.uuid.Uuid

internal object NativeImageFiles {
    private val lock = Mutex()
    private val root get() = externalDocumentsDir.path
    private val config get() = GlobalConfigStore
    private fun avatarPath(value: String) = value.takeIf { it.startsWith(ProfileImages.FILE_PREFIX) }
        ?.removePrefix(ProfileImages.FILE_PREFIX)

    private data class Entry(val type: UInt, val size: Long)
    private fun entry(path: String): Entry? = memScoped {
        val info = alloc<stat>()
        if (lstat(path, info.ptr) != 0) {
            check(errno == ENOENT) { "无法检查图片文件" }
            return@memScoped null
        }
        Entry(info.st_mode.toUInt() and S_IFMT.toUInt(), info.st_size)
    }

    private fun isDirectory(path: String) = entry(path)?.type == S_IFDIR.toUInt()
    private fun isUsable(path: String): Boolean {
        val info = entry(path) ?: return false
        check(info.type == S_IFREG.toUInt()) { "图片不是普通文件" }
        return info.size > 0
    }

    private fun reclaim(path: String?) {
        if (path == null) return
        try {
            val avatar = avatarPath(config.customAvatar)
            val background = config.backgroundImage?.path
            if (!ManagedImages.canReclaim(root, path, avatar, background)) return
            if (!isDirectory(root)) return
            if (!ManagedImages.isImport(root, path) &&
                (!isDirectory("$root/Pictures") || !isDirectory("$root/Pictures/background"))) return
            if (entry(path)?.type != S_IFREG.toUInt()) return
            // 旧配置也可能通过其他拼写或符号链接引用同一文件，解析失败时保留文件。
            val canonical = PlatformFile(path).absolutePath()
            if (listOfNotNull(avatar, background).any { PlatformFile(it).absolutePath() == canonical }) return
            check(unlink(path) == 0) { "无法回收旧图片" }
        } catch (error: Exception) {
            Logger.w(error) { "Failed to reclaim unused image" }
        }
    }

    private suspend fun replaceImport(path: String?, previous: () -> String?, persist: () -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (path != null) {
                    require(ManagedImages.isImport(root, path) && isDirectory(root) && isUsable(path)) { "所选本地图片不可用" }
                }
                val old = previous()
                try {
                    persist()
                } catch (failure: Exception) {
                    // 本轮选图生成的文件在写配置失败时也要回收；两处当前引用仍受保护。
                    reclaim(path)
                    throw failure
                }
                reclaim(old)
            }
        }

    suspend fun setAvatar(value: String) =
        replaceImport(avatarPath(value), { avatarPath(config.customAvatar) }) {
            config.customAvatar = value
            ProfileImages.updateCustomAvatar(value)
        }

    suspend fun setBackground(path: String?) =
        replaceImport(path, { config.backgroundImage?.path }) {
            config.backgroundImage = path?.let { PlatformFile(it) }
        }

    suspend fun useRemote(name: RemoteImageName, download: suspend () -> ByteArray) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(isDirectory(root)) { "图片目录不可用" }
            val pictures = "$root/Pictures"
            val directory = "$pictures/background"
            for (dir in listOf(pictures, directory)) {
                if (entry(dir) == null) SystemFileSystem.createDirectories(Path(dir))
                check(isDirectory(dir)) { "背景图库目录不可用" }
            }
            val old = config.backgroundImage?.path
            val target = Path(directory, name.fileName)
            var legacy: Path? = null
            if (!isUsable(target.toString())) {
                // 优先迁移当前选中的旧缓存，下载链接哈希完全相同才允许复用。
                legacy = SystemFileSystem.list(Path(directory))
                    .filter { ManagedImages.legacyHash(it.name) == name.legacyHash }
                    .sortedWith(compareByDescending<Path> { it.toString() == old }.thenByDescending { it.name })
                    .firstOrNull { entry(it.toString())?.let { f -> f.type == S_IFREG.toUInt() && f.size in 1..25L * 1024 * 1024 } == true }
                val bytes = if (legacy == null) download() else null
                check(isDirectory(root) && isDirectory(pictures) && isDirectory(directory)) { "背景图库目录不可用" }
                val temp = Path(directory, ".background-${Uuid.random()}.tmp")
                check(entry(temp.toString()) == null) { "缓存临时文件不可用" }
                try {
                    if (legacy != null) {
                        SystemFileSystem.source(legacy).buffered().use { input ->
                            SystemFileSystem.sink(temp).buffered().use { output -> output.transferFrom(input) }
                        }
                    } else {
                        SystemFileSystem.sink(temp).buffered().use { it.write(checkNotNull(bytes)) }
                    }
                    check(isUsable(temp.toString())) { "图片下载未完成" }
                    SystemFileSystem.atomicMove(temp, target)
                } finally {
                    SystemFileSystem.delete(temp, mustExist = false)
                }
            }
            config.backgroundImage = PlatformFile(target)
            reclaim(old)
            if (legacy != null && legacy.toString() != old) reclaim(legacy.toString())
        }
    }
}
