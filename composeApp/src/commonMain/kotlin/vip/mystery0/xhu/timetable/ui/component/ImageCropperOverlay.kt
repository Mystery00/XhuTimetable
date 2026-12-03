package vip.mystery0.xhu.timetable.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import com.attafitamim.krop.core.crop.CropState
import com.attafitamim.krop.core.crop.CropperStyle
import com.attafitamim.krop.core.crop.DefaultCropperStyle
import com.attafitamim.krop.core.crop.LocalCropperStyle
import com.attafitamim.krop.ui.CropperPreview
import com.attafitamim.krop.ui.DefaultControls
import com.attafitamim.krop.ui.DefaultTopBar
import vip.mystery0.xhu.timetable.base.HandleBackPress

/**
 * 使用页面内全屏浮层替代 Krop 内置的 ImageCropperDialog（系统级 Modal Dialog），
 * 避免 iOS 端在相册选择器与系统 Modal Dialog 连续切换/关闭时造成页面卡死无法点击或返回。
 */
@Composable
fun XhuImageCropperOverlay(
    state: CropState,
    style: CropperStyle = DefaultCropperStyle,
) {
    LaunchedEffect(state, style) {
        state.setInitialState(style)
    }
    HandleBackPress(enabled = true) {
        state.done(accept = false)
    }
    val interactionSource = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalCropperStyle provides style) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {},
                ),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                DefaultTopBar(state)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds(),
                ) {
                    CropperPreview(state = state, modifier = Modifier.fillMaxSize())
                    DefaultControls(state)
                }
            }
        }
    }
}

/**
 * 将裁剪后的 ImageBitmap 编码为 JPEG 字节数组。
 * 规避 Krop 0.2.0 在非 Android 端调用旧版 Skiko Image.encodeToData 符号导致的运行时链接错误。
 */
expect suspend fun ImageBitmap.encodeToJpegByteArray(quality: Int = 90): ByteArray
