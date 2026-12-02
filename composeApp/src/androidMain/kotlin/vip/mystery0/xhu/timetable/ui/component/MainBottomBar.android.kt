package vip.mystery0.xhu.timetable.ui.component

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassDefaults
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.glass.material3.material3
import vip.mystery0.xhu.timetable.ui.theme.isDarkMode

@Composable
internal actual fun PlatformGlassFloatingBottomBar(
    items: List<MainBottomBarItem>,
    selectedIndex: Int,
    hazeState: HazeState,
    hasBg: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
) {
    // 运行时兜底校验：仅 Android 13+ (API 33+) 允许渲染 AGSL 液态玻璃
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        FloatingBlurBottomBar(
            items = items,
            selectedIndex = selectedIndex,
            hazeState = hazeState,
            hasBg = hasBg,
            onSelect = onSelect,
            modifier = modifier,
        )
        return
    }

    val isDark = isDarkMode()
    // Haze 的 GlassStyle.regular 默认按系统 LocalConfiguration.uiMode 切换明暗预设；
    // 当系统与应用深浅色不一致时，显式按应用 isDarkMode() 覆盖全部明暗光学参数。
    val baseGlassStyle = GlassStyle.regular.material3()
    val glassStyle = remember(baseGlassStyle, isDark) {
        baseGlassStyle.then {
            shape(FloatingCapsuleShape)
            if (isDark) {
                specularIntensity(0.38f)
                edgeShadow(Color.Black.copy(alpha = 0.32f))
                ambientResponse(0.08f)
                contrast(0.08f)
                whitePoint(-0.22f)
                chromaMultiplier(1.1f)
            } else {
                specularIntensity(0.48f)
                edgeShadow(GlassDefaults.edgeShadow)
                ambientResponse(0.15f)
                contrast(0f)
                whitePoint(0.55f)
                chromaMultiplier(1.5f)
            }
        }
    }

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = FLOATING_BOTTOM_BAR_BOTTOM_MARGIN)
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .height(FLOATING_BOTTOM_BAR_HEIGHT)
            .clip(FloatingCapsuleShape)
            .hazeGlass(
                input = HazeInput.Sources(hazeState),
                style = glassStyle,
            ),
    ) {
        FloatingBottomBarItemsRow(
            items = items,
            selectedIndex = selectedIndex,
            glassMode = true,
            onSelect = onSelect,
        )
    }
}
