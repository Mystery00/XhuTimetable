package vip.mystery0.xhu.timetable.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import multiplatform.network.cmptoast.showToast
import org.koin.compose.viewmodel.koinViewModel
import vip.mystery0.xhu.timetable.ui.navigation.LocalNavController
import vip.mystery0.xhu.timetable.ui.navigation.RouteMain
import vip.mystery0.xhu.timetable.ui.navigation.RouteSplashImage
import vip.mystery0.xhu.timetable.ui.navigation.replaceTo
import vip.mystery0.xhu.timetable.viewmodel.SplashImageViewModel
import vip.mystery0.xhu.timetable.viewmodel.shouldNavigateToMainFromSplash

@Composable
fun SplashImageScreen(
    splashFilePath: String?,
    splashId: Long,
    toMain: (() -> Unit)? = null,
) {
    val navController = if (toMain == null) LocalNavController.current else null
    val navigateToMain = remember(toMain, navController) {
        var navigated = false
        {
            if (!navigated) {
                navigated = true
                if (toMain != null) {
                    toMain()
                } else {
                    navController?.replaceTo<RouteSplashImage>(RouteMain)
                }
            }
        }
    }
    if (splashFilePath.isNullOrBlank() || splashId == -1L) {
        LaunchedEffect(Unit) {
            navigateToMain()
        }
        return
    }
    val viewModel = koinViewModel<SplashImageViewModel>()

    val timer by viewModel.timerState.collectAsState()
    val showSplashBackgroundColor by viewModel.showSplashBackgroundColor.collectAsState()
    val showSplashLocationUrl by viewModel.showSplashLocationUrl.collectAsState()
    val showSplashFile by viewModel.showSplashFile.collectAsState()

    val uriHandler = LocalUriHandler.current

    LaunchedEffect(splashFilePath, splashId) {
        viewModel.startInit(splashFilePath, splashId)
    }

    LaunchedEffect(timer) {
        if (shouldNavigateToMainFromSplash(timer)) {
            navigateToMain()
        }
    }

    Box(
        modifier = Modifier
            .background(
                showSplashBackgroundColor ?: MaterialTheme.colorScheme.background
            )
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    val targetUrl = showSplashLocationUrl
                    if (!targetUrl.isNullOrBlank()) {
                        runCatching { uriHandler.openUri(targetUrl) }
                    }
                }
            )
    ) {
        if (showSplashFile != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalPlatformContext.current)
                    .data(showSplashFile)
                    .crossfade(true)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize(),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(min = 82.dp)
                .clip(CircleShape)
                .background(Color(0x73000000))
                .border(0.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        viewModel.skip()
                    }
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = if (timer > 0) "跳 过 $timer" else "跳 过",
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.Center,
                ),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(min = 64.dp)
                .clip(CircleShape)
                .background(Color(0x73000000))
                .border(0.5.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        viewModel.hide()
                        showToast("启动图将会隐藏7天")
                    }
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = "隐藏",
                style = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}