package vip.mystery0.xhu.timetable.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import dev.chrisbanes.haze.HazeState
import platform.UIKit.UIView
import vip.mystery0.xhu.timetable.ui.theme.isDarkMode
import vip.mystery0.xhu.timetable.ui.theme.isIosLiquidGlassSupported

data class IosGlassTabItem(
    val id: String,
    val label: String,
    val showBadge: Boolean,
)

interface IosNativeGlassBottomBarFactory {
    fun createView(
        items: List<IosGlassTabItem>,
        selectedIndex: Int,
        isDark: Boolean,
        primaryColorArgb: Int,
        onSelect: (Int) -> Unit,
    ): UIView

    fun updateView(
        view: UIView,
        items: List<IosGlassTabItem>,
        selectedIndex: Int,
        isDark: Boolean,
        primaryColorArgb: Int,
        onSelect: (Int) -> Unit,
    )
}

object IosGlassBottomBarRegistry {
    var factory: IosNativeGlassBottomBarFactory? = null
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun PlatformGlassFloatingBottomBar(
    items: List<MainBottomBarItem>,
    selectedIndex: Int,
    hazeState: HazeState,
    hasBg: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
) {
    val nativeFactory = IosGlassBottomBarRegistry.factory
    if (!isIosLiquidGlassSupported() || nativeFactory == null) {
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
    val primaryColorArgb = MaterialTheme.colorScheme.primary.toArgb()
    val iosItems = remember(items) {
        items.map { IosGlassTabItem(id = it.id, label = it.label, showBadge = it.showBadge) }
    }

    UIKitView(
        factory = {
            nativeFactory.createView(
                items = iosItems,
                selectedIndex = selectedIndex,
                isDark = isDark,
                primaryColorArgb = primaryColorArgb,
                onSelect = onSelect,
            )
        },
        update = { view ->
            nativeFactory.updateView(
                view = view,
                items = iosItems,
                selectedIndex = selectedIndex,
                isDark = isDark,
                primaryColorArgb = primaryColorArgb,
                onSelect = onSelect,
            )
        },
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = FLOATING_BOTTOM_BAR_BOTTOM_MARGIN)
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .height(FLOATING_BOTTOM_BAR_HEIGHT),
        properties = UIKitInteropProperties(
            placedAsOverlay = true,
        ),
    )
}
