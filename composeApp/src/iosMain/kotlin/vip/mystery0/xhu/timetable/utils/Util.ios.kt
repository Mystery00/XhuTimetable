package vip.mystery0.xhu.timetable.utils

import co.touchlab.kermit.Logger
import platform.UIKit.UIPasteboard
import vip.mystery0.xhu.timetable.config.toast.showShortToast
import kotlin.concurrent.Volatile

object IosNetworkMonitor {
    @Volatile
    private var online: Boolean = true

    fun updateStatus(isOnline: Boolean) {
        online = isOnline
    }

    fun isOnline(): Boolean = online
}

actual fun isOnline(): Boolean = IosNetworkMonitor.isOnline()

actual fun copyToClipboard(text: String) {
    val pasteboard = UIPasteboard.generalPasteboard
    pasteboard.string = text
    showShortToast("文本已经复制到剪切板")
}

actual fun forceExit() {
    Logger.i("force exit in ios")
    kotlin.system.exitProcess(10)
}