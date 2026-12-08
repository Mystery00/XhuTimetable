package vip.mystery0.xhu.timetable.viewmodel

import co.touchlab.kermit.Logger
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.toKotlinxIoPath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import vip.mystery0.xhu.timetable.config.externalPictureDir
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.config.store.setCacheStore
import vip.mystery0.xhu.timetable.model.response.Splash
import vip.mystery0.xhu.timetable.platform.ArkTsBridge
import vip.mystery0.xhu.timetable.utils.isOnline
import vip.mystery0.xhu.timetable.utils.md5
import vip.mystery0.xhu.timetable.utils.now
import vip.mystery0.xhu.timetable.utils.sha1
import vip.mystery0.xhu.timetable.utils.sha256
import kotlin.time.Clock

private val downloadLock = Mutex()
private val directory get() = Path(externalPictureDir.toKotlinxIoPath(), "splash")
private val ownedName = Regex("[a-fA-F0-9]{64}\\.[a-zA-Z0-9]{1,8}")
private val partialName = Regex("[a-fA-F0-9]{64}\\.[a-zA-Z0-9]{1,8}\\.[0-9a-f-]{36}\\.part")
private fun Splash.filename(): String =
    "${splashId.toString().sha1()}-${imageUrl.md5()}".sha256() + "." + SplashPolicy.extension(imageUrl)

private fun usable(path: Path) = SystemFileSystem.metadataOrNull(path)?.let { it.isRegularFile && it.size > 0 } == true

internal suspend fun cachedSplashFileCount(): Int = withContext(Dispatchers.IO) {
    val dir = directory
    if (SystemFileSystem.exists(dir)) SystemFileSystem.list(dir).count { ownedName.matches(it.name) && usable(it) } else 0
}

internal suspend fun cachedLaunchSplash(): JsonObject? = withContext(Dispatchers.IO) {
    if (SplashPolicy.hidden(LocalDate.now(), getCacheStore { hideSplashBefore })) return@withContext null
    val now = Clock.System.now().toEpochMilliseconds()
    val dir = directory
    val splash = getCacheStore { splashList }.filter {
        SplashPolicy.visible(it.startShowTime.toEpochMilliseconds(), it.endShowTime.toEpochMilliseconds(), it.showTime, now) &&
            usable(Path(dir, it.filename()))
    }.randomOrNull() ?: return@withContext null
    buildJsonObject {
        put("path", PlatformFile(Path(dir, splash.filename())).absolutePath())
        put("seconds", splash.showTime)
        put("link", splash.locationUrl.trim())
        put("background", splash.backgroundColor.trim().removePrefix("#").takeIf {
            it.matches(Regex("(?:[a-fA-F0-9]{6}|[a-fA-F0-9]{8})"))
        }?.let { "#$it" }.orEmpty())
    }
}

internal suspend fun hideLaunchSplash() = setCacheStore {
    hideSplashBefore = SplashPolicy.hideUntil(LocalDate.now())
}

internal suspend fun discardBrokenSplash(name: String) = withContext(Dispatchers.IO) {
    require(ownedName.matches(name)) { "启动图文件名无效" }
    SystemFileSystem.delete(Path(directory, name), mustExist = false)
}

actual suspend fun doPlatformInit() {
}

actual suspend fun doCheckDownloadSplash() = withContext(Dispatchers.IO) {
    downloadLock.withLock {
        if (SplashPolicy.hidden(LocalDate.now(), getCacheStore { hideSplashBefore })) return@withLock
        val dir = directory
        val manifest = getCacheStore { splashList }
        if (!SplashPolicy.shouldRefresh(manifest.isNotEmpty(), SystemFileSystem.exists(dir))) return@withLock
        SystemFileSystem.createDirectories(dir)
        val now = Clock.System.now()
        // 预取尚未开始的活动；结束、下线或无展示时长的活动不再占用缓存。
        val wanted = manifest.filter { it.showTime > 0 && it.endShowTime >= now && it.startShowTime <= it.endShowTime }
            .associateBy { it.filename() }
        for (path in SystemFileSystem.list(dir)) {
            if (partialName.matches(path.name) || (ownedName.matches(path.name) && path.name !in wanted)) {
                SystemFileSystem.delete(path, mustExist = false)
            }
        }
        if (!isOnline()) return@withLock
        for ((name, item) in wanted) {
            if (usable(Path(dir, name))) continue
            try {
                ArkTsBridge.call("downloadSplash", buildJsonObject { put("name", name); put("url", item.imageUrl) }.toString())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w("Splash download failed", error)
            }
        }
    }
}
