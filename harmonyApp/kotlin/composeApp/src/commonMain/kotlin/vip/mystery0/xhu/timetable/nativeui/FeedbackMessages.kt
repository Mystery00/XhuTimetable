package vip.mystery0.xhu.timetable.nativeui

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import vip.mystery0.xhu.timetable.config.store.EventBus
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.config.store.setCacheStore
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.model.ws.*
import vip.mystery0.xhu.timetable.utils.asLocalDateTime

private val readCursorMutex = Mutex()

// 历史补拉与入站批次可以同时完成，读、比较和写回必须在同一临界区。
internal suspend fun markFeedbackRead(id: Long) {
    if (id <= 0) return
    readCursorMutex.withLock {
        if (id <= getCacheStore { firstFeedbackMessageId }) return
        setCacheStore { firstFeedbackMessageId = id }
    }
    EventBus.post(EventType.UPDATE_FEEDBACK_CHECK)
}

internal fun TextMessage.feedbackItem(): JsonObject {
    val visible = status == Status.NORMAL
    return displayItem(
        id = id.toString(), title = if (isMe) "我" else "开发者",
        detail = when { !visible -> "消息已撤回"; messageType == MessageType.TEXT -> content; else -> "附件" },
        time = sendTime.asLocalDateTime().toString().replace('T', ' '),
        value = status.name, status = if (isMe) "sent" else "received",
        image = if (visible && messageType == MessageType.IMAGE) content else "",
        url = if (visible && messageType != MessageType.TEXT) content else "",
    )
}
