package vip.mystery0.xhu.timetable.ui.theme

import android.os.Build

actual fun supportedBottomBarStyles(): List<BottomBarStyle> = buildList {
    add(BottomBarStyle.CLASSIC)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(BottomBarStyle.FLOATING)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(BottomBarStyle.FLOATING_GLASS)
    }
}
