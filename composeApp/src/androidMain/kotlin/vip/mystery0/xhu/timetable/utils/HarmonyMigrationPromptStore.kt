package vip.mystery0.xhu.timetable.utils

import androidx.annotation.MainThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import vip.mystery0.xhu.timetable.config.store.Store
import vip.mystery0.xhu.timetable.config.store.getConfiguration
import vip.mystery0.xhu.timetable.config.store.removeConfiguration
import vip.mystery0.xhu.timetable.config.store.setConfiguration

/** 只持久化设备频控。会话标记属于进程，不属于 Activity、账号或可恢复的 Compose 状态。 */
internal object HarmonyMigrationPromptStore {
    private const val KEY = "harmonyMigrationPromptState"
    private val json = Json { ignoreUnknownKeys = true }
    private val current = MutableStateFlow<HarmonyMigrationState?>(null)
    val state = current.asStateFlow()
    private var session = HarmonyMigrationSession()

    @MainThread
    suspend fun load() {
        if (current.value != null) return
        val saved = withContext(Dispatchers.IO) {
            val raw = Store.ConfigStore.getConfiguration(KEY, "")
            if (raw.isEmpty()) HarmonyMigrationState() else try {
                json.decodeFromString<HarmonyMigrationState>(raw)
            } catch (_: SerializationException) {
                // 无法辨认旧记录时宁可不弹；开发者仍可手动重置。
                HarmonyMigrationState(neverAsk = true)
            }
        }
        if (current.value == null) current.value = saved
    }

    // MMKV 的同一个短 JSON 一次写入；与进程标志在主线程一起更新，不在占用本次名额和显示之间挂起。
    private fun save(next: HarmonyMigrationState) {
        if (next == current.value) return
        Store.ConfigStore.setConfiguration(KEY, json.encodeToString(next))
        current.value = next
    }

    @MainThread
    fun enter(likely: Boolean, now: Long) {
        val previous = current.value ?: return
        val (next, nextSession) = HarmonyMigrationPromptPolicy.enter(previous, session, likely, now)
        save(next)
        session = nextSession
    }

    @MainThread
    fun claim(likely: Boolean, enabled: Boolean, loggedIn: Boolean, busy: Boolean, now: Long): Boolean {
        val previous = current.value ?: return false
        if (!HarmonyMigrationPromptPolicy.canShow(previous, session, likely, enabled, loggedIn, busy, now)) return false
        save(HarmonyMigrationPromptPolicy.onShown(previous, now))
        session = session.copy(shown = true)
        return true
    }

    @MainThread
    fun recordAction(action: HarmonyMigrationAction) {
        current.value?.let { save(HarmonyMigrationPromptPolicy.onAction(it, action, System.currentTimeMillis())) }
    }

    @MainThread
    fun reset() {
        Store.ConfigStore.removeConfiguration(KEY)
        current.value = HarmonyMigrationState()
        // 清空磁盘不模拟冷启动，离开设置回首页不会把同一进程再记一次。
    }
}
