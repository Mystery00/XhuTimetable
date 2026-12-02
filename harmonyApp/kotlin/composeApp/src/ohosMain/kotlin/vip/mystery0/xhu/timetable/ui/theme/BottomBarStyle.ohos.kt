package vip.mystery0.xhu.timetable.ui.theme

import vip.mystery0.xhu.timetable.platform.OhosPlatform

actual fun supportedBottomBarStyles(): List<BottomBarStyle> = buildList {
    add(BottomBarStyle.CLASSIC)
    add(BottomBarStyle.FLOATING)
    if (OhosPlatform.glassBottomBarSupported) {
        add(BottomBarStyle.FLOATING_GLASS)
    }
}
