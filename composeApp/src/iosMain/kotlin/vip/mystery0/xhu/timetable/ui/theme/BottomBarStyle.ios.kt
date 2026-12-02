package vip.mystery0.xhu.timetable.ui.theme

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.Foundation.NSProcessInfo

@OptIn(ExperimentalForeignApi::class)
internal fun isIosLiquidGlassSupported(): Boolean =
    NSProcessInfo.processInfo.operatingSystemVersion.useContents { majorVersion >= 26L }

actual fun supportedBottomBarStyles(): List<BottomBarStyle> = buildList {
    add(BottomBarStyle.CLASSIC)
    add(BottomBarStyle.FLOATING)
    if (isIosLiquidGlassSupported()) {
        add(BottomBarStyle.FLOATING_GLASS)
    }
}
