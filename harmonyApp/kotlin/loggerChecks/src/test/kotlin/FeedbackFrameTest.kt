import kotlinx.serialization.json.*
import kotlin.test.*
import vip.mystery0.xhu.timetable.nativeui.decodeFeedbackFrame
import vip.mystery0.xhu.timetable.model.ws.*

class FeedbackFrameTest {
    private fun wrap(type: String, content: String) = buildJsonObject {
        put("contentType", type)
        put("content", content)
    }.toString()

    private val data = """{"id":9007199254740993,"time":1700000000000,"fromUserId":"me","messageType":"TEXT","status":"NORMAL","content":"换行\n正文"}"""

    @Test fun decodesServerIdContentAndSender() {
        val msg = assertIs<TextMessage>(decodeFeedbackFrame(wrap("DATA", data), "me"))
        assertEquals(9007199254740993L, msg.id)
        assertEquals(1700000000000L, msg.time)
        assertEquals("换行\n正文", msg.content)
        assertTrue(msg.isMe)
        assertFalse(assertIs<TextMessage>(decodeFeedbackFrame(wrap("DATA", data), "other")).isMe)
    }

    @Test fun routesOnlyKnownSystemFrames() {
        val status = buildJsonObject {
            put("type", 1)
            put("content", """{"online":true,"onlineMessage":"在线"}""")
        }
        assertTrue(assertIs<AdminStatus>(decodeFeedbackFrame(wrap("SYSTEM", status.toString()), "me")).online)
        assertNull(decodeFeedbackFrame(wrap("SYSTEM", """{"type":999,"content":"future"}"""), "me"))
    }

    @Test fun ignoresHeartbeatsMalformedFramesAndInvalidIds() {
        listOf("", "pong", "{}", wrap("DATA", "{}"), wrap("SYSTEM", "bad"),
            wrap("DATA", data.replace("9007199254740993", "0"))).forEach {
            assertNull(decodeFeedbackFrame(it, "me"))
        }
    }
}
