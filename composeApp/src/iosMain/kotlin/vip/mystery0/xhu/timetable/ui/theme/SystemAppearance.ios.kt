package vip.mystery0.xhu.timetable.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

interface IosSystemAppearanceHandler {
    /**
     * 同步应用内深浅色覆盖策略与页面底色到 iOS 宿主视图。
     * @param overrideMode 0 = 跟随系统，1 = 强制深色，2 = 强制浅色
     */
    fun applyAppearance(overrideMode: Int, backgroundColorArgb: Int)
}

object IosSystemAppearanceRegistry {
    var handler: IosSystemAppearanceHandler? = null
}

@Composable
actual fun ApplyPlatformSystemAppearance(
    isDark: Boolean,
    backgroundColor: Color,
) {
    val mode by Theme.nightMode.collectAsState()
    val overrideMode = when (mode) {
        NightMode.ON -> 1
        NightMode.OFF -> 2
        NightMode.AUTO, NightMode.MATERIAL_YOU -> 0
    }
    val backgroundColorArgb = backgroundColor.toArgb()
    SideEffect {
        IosSystemAppearanceRegistry.handler?.applyAppearance(
            overrideMode = overrideMode,
            backgroundColorArgb = backgroundColorArgb,
        )
    }
}
