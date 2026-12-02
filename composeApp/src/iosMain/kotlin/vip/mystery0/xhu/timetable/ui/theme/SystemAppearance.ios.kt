package vip.mystery0.xhu.timetable.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

interface IosSystemAppearanceHandler {
    fun applyAppearance(isDark: Boolean, backgroundColorArgb: Int)
}

object IosSystemAppearanceRegistry {
    var handler: IosSystemAppearanceHandler? = null
}

@Composable
actual fun ApplyPlatformSystemAppearance(
    isDark: Boolean,
    backgroundColor: Color,
) {
    val backgroundColorArgb = backgroundColor.toArgb()
    SideEffect {
        IosSystemAppearanceRegistry.handler?.applyAppearance(
            isDark = isDark,
            backgroundColorArgb = backgroundColorArgb,
        )
    }
}
