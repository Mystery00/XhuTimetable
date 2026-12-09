package vip.mystery0.xhu.timetable.utils

import kotlinx.serialization.json.Json
import vip.mystery0.xhu.timetable.config.DEFAULT_HARMONY_MIGRATION_STORE_URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HarmonyMigrationPromptPolicyTest {
    private val policy = HarmonyMigrationPromptPolicy
    private val firstSeen = 1_000L
    private val day = 86_400_000L
    private val ready = HarmonyMigrationState(launchCount = 3, firstSeenMillis = firstSeen)

    private fun canShow(
        state: HarmonyMigrationState = ready,
        session: HarmonyMigrationSession = HarmonyMigrationSession(),
        likely: Boolean = true,
        enabled: Boolean = true,
        loggedIn: Boolean = true,
        busy: Boolean = false,
        now: Long = firstSeen,
    ) = policy.canShow(state, session, likely, enabled, loggedIn, busy, now)

    @Test
    fun nonContainerDoesNotConsumeThisProcessesLaunch() {
        val state = HarmonyMigrationState()
        val session = HarmonyMigrationSession()
        val (unchanged, pending) = policy.enter(state, session, likely = false, now = firstSeen)
        assertEquals(state to session, unchanged to pending)

        val now = firstSeen + 10
        assertEquals(
            state.copy(launchCount = 1, firstSeenMillis = now) to session.copy(counted = true),
            policy.enter(unchanged, pending, likely = true, now = now),
        )
    }

    @Test
    fun coldStartsWhileDisabledCountOncePerProcessDespiteRecomposition() {
        var state = HarmonyMigrationState()
        for (launch in 1..3) {
            val now = firstSeen + launch - 1
            val (entered, session) = policy.enter(state, HarmonyMigrationSession(), likely = true, now = now)
            assertEquals(launch, entered.launchCount)
            assertEquals(firstSeen, entered.firstSeenMillis)
            assertTrue(session.counted)
            assertFalse(canShow(entered, session, enabled = false, now = now))
            assertEquals(launch == 3, canShow(entered, session, enabled = true, now = now))
            repeat(3) {
                assertEquals(entered to session, policy.enter(entered, session, likely = true, now = now + it))
            }
            state = entered
        }
        assertTrue(canShow(state))
    }

    @Test
    fun gatesMustAllBeOpenEvenWhenLaunchThresholdIsMet() {
        assertTrue(canShow())
        assertFalse(canShow(likely = false))
        assertFalse(canShow(enabled = false))
        assertFalse(canShow(loggedIn = false))
        assertFalse(canShow(busy = true))
        assertFalse(canShow(ready.copy(neverAsk = true)))
        assertFalse(canShow(session = HarmonyMigrationSession(shown = true)))
    }

    @Test
    fun thirdLaunchOrTwoFullDaysSinceFirstSeenQualifies() {
        val early = ready.copy(launchCount = 2)
        assertFalse(canShow(early, now = firstSeen - 1))
        assertFalse(canShow(early, now = firstSeen + 2 * day - 1))
        assertTrue(canShow(early.copy(launchCount = 1), now = firstSeen + 2 * day))
        assertFalse(canShow(HarmonyMigrationState(), now = firstSeen + 2 * day))
        assertTrue(canShow(ready, now = firstSeen))
    }

    @Test
    fun thirdDisplayIsAllowedButNoFourthEvenAfterCooldown() {
        val previous = ready.copy(shownCount = 2, lastShownMillis = firstSeen, lastAction = "DISMISSED")
        val now = firstSeen + 30 * day
        assertTrue(canShow(previous, now = now))
        val third = policy.onShown(previous, now)
        assertFalse(canShow(third, now = now + 30 * day))
        assertFalse(canShow(third.copy(shownCount = 4), now = now + 30 * day))
    }

    @Test
    fun cooldownUsesFourteenDaysForStoreAndSevenForOtherActions() {
        val actions = mapOf("GO_STORE" to 14, "LATER" to 7, "DISMISSED" to 7, "NONE" to 7, "UNKNOWN" to 7)
        for ((action, days) in actions) {
            val previous = ready.copy(shownCount = 1, lastShownMillis = firstSeen, lastAction = action)
            val due = firstSeen + days * day
            assertFalse(canShow(previous, now = firstSeen - 1), action)
            assertFalse(canShow(previous, now = due - 1), action)
            assertTrue(canShow(previous, now = due), action)
        }
    }

    @Test
    fun displayWithoutAnActionIsPersistedAsDismissedAcrossProcessDeath() {
        val previous = ready.copy(shownCount = 1, lastShownMillis = firstSeen, lastAction = "GO_STORE")
        val now = firstSeen + 14 * day
        val shown = policy.onShown(previous, now)
        val restored = Json.decodeFromString<HarmonyMigrationState>(Json.encodeToString(shown))
        assertEquals(previous.copy(shownCount = 2, lastShownMillis = now, lastAction = "DISMISSED"), restored)
        assertFalse(canShow(restored, now = now + 1))
        assertTrue(canShow(restored, now = now + 7 * day))
    }

    @Test
    fun recordingAnActionDoesNotCountAnotherDisplayAndCooldownStartsAtTheAction() {
        val shown = policy.onShown(ready, firstSeen)
        val actedAt = firstSeen + day
        for (action in listOf("GO_STORE", "LATER", "DISMISSED")) {
            assertEquals(
                shown.copy(lastShownMillis = actedAt, lastAction = action),
                policy.onAction(shown, HarmonyMigrationAction.valueOf(action), actedAt),
            )
        }
        val store = policy.onAction(shown, HarmonyMigrationAction.GO_STORE, actedAt)
        assertFalse(canShow(store, now = firstSeen + 14 * day))
        assertTrue(canShow(store, now = actedAt + 14 * day))
    }

    @Test
    fun neverAskPersistsDismissalAndIsNotUndoneBySubsequentActions() {
        val shown = policy.onShown(ready, firstSeen)
        val now = firstSeen + 1
        val optedOut = policy.onAction(shown, HarmonyMigrationAction.NEVER_ASK, now)
        assertEquals(shown.copy(lastShownMillis = now, lastAction = "DISMISSED", neverAsk = true), optedOut)
        val later = policy.onAction(optedOut, HarmonyMigrationAction.LATER, now + 1)
        assertFalse(canShow(later, now = now + 30 * day))
    }

    @Test
    fun previewStoreLinkAndEligibilityChecksDoNotConsumeTheAutomaticPrompt() {
        val (state, session) = policy.enter(ready.copy(launchCount = 2), HarmonyMigrationSession(), true, firstSeen)
        repeat(3) {
            policy.storeUri("store://details?id=preview")
            assertTrue(canShow(state, session))
        }
        assertEquals(3, state.launchCount)
        assertEquals(1, policy.onShown(state, firstSeen).shownCount)
    }

    @Test
    fun validStoreLinksWithAuthorityAreReturnedIntact() {
        for (raw in listOf("store://details", "store://example.com/a%20b?x=1&y=2#section")) {
            assertEquals(raw, policy.storeUri(raw))
        }
        assertEquals("store://details?id=C123", policy.storeUri("STORE://details?id=C123"))
    }

    @Test
    fun blankMalformedAndNonStoreLinksUseTheFeatureDefault() {
        val fallback = DEFAULT_HARMONY_MIGRATION_STORE_URI
        for (raw in listOf(
            "", " \t\n", "https://example.com", "market://details", "appmarket://details", "intent://details",
            "//example.com/app", "store:", "store:details", "store://", "store:///path", "store://?id=app",
            " store://details", "store://details ", "store://bad host/path", "store://host/%zz", "store://[broken",
            "store://@/detail", "store://:/detail", "store://appgallery.huawei.com:not-a-port/detail",
        )) {
            assertEquals(fallback, policy.storeUri(raw), "raw=[$raw]")
        }
    }
}
