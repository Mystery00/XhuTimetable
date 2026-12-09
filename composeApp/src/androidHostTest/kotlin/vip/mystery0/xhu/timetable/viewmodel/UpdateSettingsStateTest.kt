package vip.mystery0.xhu.timetable.viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import vip.mystery0.xhu.timetable.model.entity.VersionChannel
import vip.mystery0.xhu.timetable.model.response.ClientVersion
import vip.mystery0.xhu.timetable.repository.CheckVersionResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateSettingsStateTest {
    @Test
    fun bothCheckButtonsShareOneRequestAndOnlyNotifyOnCompletion() = runBlocking {
        val response = CompletableDeferred<CheckVersionResult>()
        val requests = mutableListOf<Boolean>()
        val messages = mutableListOf<String>()
        val state = UpdateSettingsState({ requests.add(it); response.await() }, {}, messages::add)
        val first = launch(start = CoroutineStart.UNDISPATCHED) { state.check(forceBeta = true) }
        assertTrue(state.status.value.checking)
        assertEquals("正在检查更新…", state.status.value.hint)
        state.check(forceBeta = false)
        assertTrue(messages.isEmpty())
        response.complete(CheckVersionResult.UpToDate)
        first.join()
        assertEquals(listOf(true), requests)
        assertEquals(listOf("当前已是最新版本"), messages)
        assertFalse(state.status.value.checking)
        assertTrue(state.status.value.forceBeta)
        assertEquals(messages.single(), state.status.value.hint)
    }

    @Test
    fun completedChecksExposeTheActualResult() = runBlocking {
        val cases = listOf(
            CheckVersionResult.Disabled to "当前渠道不支持应用内更新",
            CheckVersionResult.Offline to "网络未连接，请检查网络后重试",
            CheckVersionResult.Failed("HTTP 503") to "检查更新失败：HTTP 503",
            CheckVersionResult.Found(ClientVersion.EMPTY.copy(versionName = "2.0")) to "发现新版本 2.0",
        )
        for ((result, expected) in cases) {
            val messages = mutableListOf<String>()
            val state = UpdateSettingsState({ result }, {}, messages::add)
            state.check(false)
            assertEquals(expected, state.status.value.hint)
            assertEquals(listOf(expected), messages)
        }
    }

    @Test
    fun onlyChangingChannelSavesThenChecksThePersistedSelection() = runBlocking {
        var channel = VersionChannel.BETA
        val events = mutableListOf<String>()
        val state = UpdateSettingsState(
            { forced -> events.add("check:$channel:$forced"); CheckVersionResult.UpToDate },
            { channel = it; events.add("save:$it") },
            events::add,
        )
        state.loadChannel { channel }
        assertEquals(VersionChannel.BETA, state.channel.value)
        state.changeChannel(VersionChannel.BETA)
        assertTrue(events.isEmpty())
        state.changeChannel(VersionChannel.STABLE)
        assertEquals(VersionChannel.STABLE, state.channel.value)
        assertEquals(listOf("save:STABLE", "已切换至稳定版", "check:STABLE:false", "当前已是最新版本"), events)
    }

    @Test
    fun failedChannelSaveKeepsSelectionAndDoesNotCheck() = runBlocking {
        val messages = mutableListOf<String>()
        val state = UpdateSettingsState(
            { error("不应发起版本检查") },
            { error("写入失败") },
            messages::add,
        )
        state.loadChannel { VersionChannel.STABLE }
        state.changeChannel(VersionChannel.BETA)
        assertEquals(VersionChannel.STABLE, state.channel.value)
        assertFalse(state.status.value.checking)
        assertEquals("切换更新渠道失败：写入失败", messages.single())
    }
}
