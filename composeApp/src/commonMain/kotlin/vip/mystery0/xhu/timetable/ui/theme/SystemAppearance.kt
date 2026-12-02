package vip.mystery0.xhu.timetable.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
fun SetSystemAppearance(
    isDark: Boolean,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
) {
    LaunchedEffect(isDark) {
        SystemAppearanceManager.isDarkState.value = isDark
    }
    ApplyPlatformSystemAppearance(
        isDark = isDark,
        backgroundColor = backgroundColor,
    )
}

@Composable
expect fun ApplyPlatformSystemAppearance(
    isDark: Boolean,
    backgroundColor: Color,
)

object SystemAppearanceManager {
    val isDarkState = MutableStateFlow(false)
}