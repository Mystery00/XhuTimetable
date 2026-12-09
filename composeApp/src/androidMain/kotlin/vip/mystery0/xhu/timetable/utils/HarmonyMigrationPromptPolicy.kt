package vip.mystery0.xhu.timetable.utils

import kotlinx.serialization.Serializable
import vip.mystery0.xhu.timetable.config.DEFAULT_HARMONY_MIGRATION_STORE_URI
import java.net.URI
import java.net.URISyntaxException

@Serializable
internal data class HarmonyMigrationState(
    val launchCount: Int = 0,
    val firstSeenMillis: Long = 0,
    val shownCount: Int = 0,
    val lastShownMillis: Long = 0,
    val lastAction: String = "NONE",
    val neverAsk: Boolean = false,
)

internal data class HarmonyMigrationSession(
    val counted: Boolean = false,
    val shown: Boolean = false,
)

internal enum class HarmonyMigrationAction { LATER, GO_STORE, DISMISSED, NEVER_ASK }

internal object HarmonyMigrationPromptPolicy {
    private const val DAY_MILLIS = 24L * 60 * 60 * 1_000

    fun enter(
        state: HarmonyMigrationState,
        session: HarmonyMigrationSession,
        likely: Boolean,
        now: Long,
    ): Pair<HarmonyMigrationState, HarmonyMigrationSession> {
        if (!likely || session.counted) return state to session
        return state.copy(
            launchCount = state.launchCount + 1,
            firstSeenMillis = if (state.firstSeenMillis == 0L) now else state.firstSeenMillis,
        ) to session.copy(counted = true)
    }

    fun canShow(
        state: HarmonyMigrationState,
        session: HarmonyMigrationSession,
        likely: Boolean,
        enabled: Boolean,
        loggedIn: Boolean,
        busy: Boolean,
        now: Long,
    ): Boolean {
        if (!likely || !enabled || !loggedIn || busy || state.neverAsk || session.shown) return false
        if (state.shownCount >= 3) return false

        val oldEnough = state.firstSeenMillis > 0 && now >= state.firstSeenMillis &&
                now - state.firstSeenMillis >= 2 * DAY_MILLIS
        if (state.launchCount < 3 && !oldEnough) return false
        if (state.shownCount == 0) return true

        val cooldown = if (state.lastAction == "GO_STORE") 14 * DAY_MILLIS else 7 * DAY_MILLIS
        return now >= state.lastShownMillis && now - state.lastShownMillis >= cooldown
    }

    // 先按关闭落盘，即使进程在用户操作前退出，也不会在冷启动时立刻重弹。
    fun onShown(state: HarmonyMigrationState, now: Long): HarmonyMigrationState = state.copy(
        shownCount = state.shownCount + 1,
        lastShownMillis = now,
        lastAction = "DISMISSED",
    )

    fun onAction(state: HarmonyMigrationState, action: HarmonyMigrationAction, now: Long): HarmonyMigrationState = state.copy(
        lastShownMillis = now,
        lastAction = if (action == HarmonyMigrationAction.NEVER_ASK) HarmonyMigrationAction.DISMISSED.name else action.name,
        neverAsk = state.neverAsk || action == HarmonyMigrationAction.NEVER_ASK,
    )

    fun storeUri(raw: String): String {
        val uri = try {
            URI(raw)
        } catch (_: URISyntaxException) {
            null
        }
        if (uri == null || !uri.scheme.equals("store", ignoreCase = true) || uri.host.isNullOrBlank()) {
            return DEFAULT_HARMONY_MIGRATION_STORE_URI
        }
        // Android IntentFilter 的 scheme 匹配区分大小写，路径与查询的原始转义则必须保留。
        return "store:" + raw.substringAfter(':')
    }
}
