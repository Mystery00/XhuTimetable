package vip.mystery0.xhu.timetable.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import org.jetbrains.compose.resources.DrawableResource
import vip.mystery0.xhu.timetable.ui.theme.isDarkMode
import vip.mystery0.xhu.timetable.ui.theme.stateOf

internal val FLOATING_BOTTOM_BAR_HEIGHT = 64.dp
internal val FLOATING_BOTTOM_BAR_BOTTOM_MARGIN = 12.dp
internal val FLOATING_BOTTOM_BAR_CONTENT_INSET = FLOATING_BOTTOM_BAR_HEIGHT + FLOATING_BOTTOM_BAR_BOTTOM_MARGIN + 12.dp
internal val FloatingCapsuleShape = RoundedCornerShape(percent = 50)

internal data class MainBottomBarItem(
    val id: String,
    val label: String,
    val icon: Pair<Pair<DrawableResource, DrawableResource>, Pair<DrawableResource, DrawableResource>>,
    val showBadge: Boolean = false,
)

@Composable
internal fun FloatingBlurBottomBar(
    items: List<MainBottomBarItem>,
    selectedIndex: Int,
    hazeState: HazeState,
    hasBg: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isDarkMode()
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val tintColor = if (isDark) {
        surfaceColor.copy(alpha = if (hasBg) 0.58f else 0.66f)
    } else {
        surfaceColor.copy(alpha = if (hasBg) 0.68f else 0.74f)
    }
    val borderColor = if (isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    val blurStyle = remember(surfaceColor, tintColor) {
        HazeBlurStyle {
            blurEnabled(true)
            blurRadius(22.dp)
            noiseFactor(0.03f)
            backgroundColor(surfaceColor)
            colorEffects(listOf(HazeColorEffect.tint(tintColor)))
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
            .shadow(
                elevation = 10.dp,
                shape = FloatingCapsuleShape,
                ambientColor = Color.Black.copy(alpha = if (isDark) 0.32f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (isDark) 0.42f else 0.20f),
            )
            .clip(FloatingCapsuleShape)
            .hazeBlur(
                input = HazeInput.Sources(hazeState),
                style = blurStyle,
            )
            .border(
                border = BorderStroke(0.75.dp, borderColor),
                shape = FloatingCapsuleShape,
            ),
    ) {
        FloatingBottomBarItemsRow(
            items = items,
            selectedIndex = selectedIndex,
            glassMode = false,
            onSelect = onSelect,
        )
    }
}

@Composable
internal fun FloatingBottomBarItemsRow(
    items: List<MainBottomBarItem>,
    selectedIndex: Int,
    glassMode: Boolean,
    onSelect: (Int) -> Unit,
) {
    if (items.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(items.indices)
    val isDark = isDarkMode()
    val selectedBackground = if (glassMode) {
        if (isDark) {
            Color.White.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        }
    } else {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = if (isDark) 0.85f else 0.92f)
    }
    val selectedBorderColor = if (glassMode) {
        if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.55f)
    } else {
        Color.Transparent
    }

    val tabIds = remember(items) { items.map { it.id } }
    val animatedIndex = key(tabIds) {
        animateFloatAsState(
            targetValue = clampedIndex.toFloat(),
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 520f),
            label = "floatingTabIndex",
        )
    }
    val gap = 4.dp
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        val density = LocalDensity.current
        val gapPx = with(density) { gap.roundToPx() }
        // 胶囊和点击区域使用同一整数像素槽宽，整行居中分摊取整余量。
        val slotPx = ((constraints.maxWidth - gapPx * (items.size - 1)) / items.size).coerceAtLeast(0)
        val slotWidth = with(density) { slotPx.toDp() }
        val stepPx = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -(slotPx + gapPx) else slotPx + gapPx
        Box {
            Box(
                modifier = Modifier
                    .width(slotWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = stepPx * animatedIndex.value.coerceIn(0f, items.lastIndex.toFloat())
                    }
                    .background(selectedBackground, FloatingCapsuleShape)
                    .then(
                        if (glassMode) {
                            Modifier.border(0.75.dp, selectedBorderColor, FloatingCapsuleShape)
                        } else {
                            Modifier
                        }
                    ),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                items.forEachIndexed { index, item ->
                    key(item.id) {
                        FloatingBottomBarItem(
                            item = item,
                            checked = index == clampedIndex,
                            modifier = Modifier.width(slotWidth).fillMaxHeight(),
                            onClick = { onSelect(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingBottomBarItem(
    item: MainBottomBarItem,
    checked: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(FloatingCapsuleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BadgedBox(
                badge = {
                    if (item.showBadge) {
                        Badge(containerColor = MaterialTheme.colorScheme.error)
                    }
                },
            ) {
                Icon(
                    painter = stateOf(checked = checked, pair = item.icon),
                    tint = Color.Unspecified,
                    modifier = Modifier.size(22.dp),
                    contentDescription = item.label,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.label,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal expect fun PlatformGlassFloatingBottomBar(
    items: List<MainBottomBarItem>,
    selectedIndex: Int,
    hazeState: HazeState,
    hasBg: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
)
