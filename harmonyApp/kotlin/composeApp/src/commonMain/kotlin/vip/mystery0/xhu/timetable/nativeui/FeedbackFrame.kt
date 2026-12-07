package vip.mystery0.xhu.timetable.nativeui

import vip.mystery0.xhu.timetable.model.ws.*
import vip.mystery0.xhu.timetable.utils.parseJsonToObj

// 与共享端使用相同的线协议；未知系统帧、心跳及坏帧不应记录正文或中断后续消费。
internal fun decodeFeedbackFrame(raw: String, studentId: String): Any? {
    return try {
        val wrapper = raw.parseJsonToObj<ClientMessageWrapper>()
        when (wrapper.contentType) {
            ClientMessageContentType.DATA -> wrapper.content.parseJsonToObj<TextMessage>()
                .takeIf { it.id > 0 }?.let { it.copy(isMe = it.fromUserId == studentId) }
            ClientMessageContentType.SYSTEM -> {
                val system = wrapper.content.parseJsonToObj<UnknownSystemMessage>()
                if (system.type == WsMessageType.ADMIN_STATUS.type) system.content.parseJsonToObj<AdminStatus>() else null
            }
        }
    } catch (_: IllegalArgumentException) {
        null
    }
}
