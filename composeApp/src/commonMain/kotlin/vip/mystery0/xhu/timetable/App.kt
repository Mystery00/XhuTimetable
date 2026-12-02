package vip.mystery0.xhu.timetable

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import io.github.vinceglb.filekit.coil.addPlatformFileSupport
import vip.mystery0.xhu.timetable.config.store.EventBus
import vip.mystery0.xhu.timetable.config.store.getCacheStore
import vip.mystery0.xhu.timetable.feature.FeatureHub
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.push.initPush
import vip.mystery0.xhu.timetable.ui.navigation.LocalNavController
import vip.mystery0.xhu.timetable.ui.navigation.Nav
import vip.mystery0.xhu.timetable.ui.navigation.Navs
import vip.mystery0.xhu.timetable.ui.theme.SetSystemAppearance
import vip.mystery0.xhu.timetable.ui.theme.XhuTimetableTheme
import vip.mystery0.xhu.timetable.ui.theme.isDarkMode

private const val NAV_ANIM_DURATION = 260
private const val SWIPE_EDGE_RIGHT = 1

@Composable
fun App(startRoute: Nav) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val allowPrivacy = getCacheStore { allowPrivacy }
        if (allowPrivacy) {
            FeatureHub.start(scope)
            initPush()
        } else {
            EventBus.flow.collect { event ->
                if (event.peekContent() == EventType.ALLOW_PRIVACY) {
                    if (event.getContentIfNotHandled() == EventType.ALLOW_PRIVACY) {
                        FeatureHub.start(scope)
                        initPush()
                    }
                }
            }
        }
    }
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components {
                addPlatformFileSupport()
            }
            .build()
    }
    val navController = rememberNavController()
    XhuTimetableTheme {
        val backgroundColor = MaterialTheme.colorScheme.background
        SetSystemAppearance(
            isDark = isDarkMode(),
            backgroundColor = backgroundColor,
        )
        CompositionLocalProvider(LocalNavController provides navController) {
            // 为 NavHost 提供与当前主题一致的不透明底板，避免系统日间/应用深色时转场淡入淡出露出白色窗口底色
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = backgroundColor,
            ) {
                NavHost(
                    modifier = Modifier.fillMaxSize(),
                    navController = navController,
                    startDestination = startRoute,
                    enterTransition = {
                        fadeIn(
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing)
                        ) + slideIntoContainer(
                            AnimatedContentTransitionScope.SlideDirection.Start,
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing),
                            initialOffset = { it / 8 },
                        )
                    },
                    exitTransition = {
                        fadeOut(
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing)
                        ) + slideOutOfContainer(
                            AnimatedContentTransitionScope.SlideDirection.Start,
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing),
                            targetOffset = { it / 12 },
                        )
                    },
                    popEnterTransition = {
                        slideIntoContainer(
                            AnimatedContentTransitionScope.SlideDirection.End,
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing),
                            initialOffset = { it / 12 },
                        ) + fadeIn(
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing)
                        )
                    },
                    popExitTransition = {
                        slideOutOfContainer(
                            AnimatedContentTransitionScope.SlideDirection.End,
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing),
                            targetOffset = { it / 8 },
                        ) + fadeOut(
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing)
                        )
                    },
                    predictivePopEnterTransition = { swipeEdge ->
                        val direction = if (swipeEdge == SWIPE_EDGE_RIGHT) {
                            AnimatedContentTransitionScope.SlideDirection.Start
                        } else {
                            AnimatedContentTransitionScope.SlideDirection.End
                        }
                        slideIntoContainer(
                            direction,
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing),
                            initialOffset = { it / 12 },
                        ) + fadeIn(
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing)
                        )
                    },
                    predictivePopExitTransition = { swipeEdge ->
                        val direction = if (swipeEdge == SWIPE_EDGE_RIGHT) {
                            AnimatedContentTransitionScope.SlideDirection.Start
                        } else {
                            AnimatedContentTransitionScope.SlideDirection.End
                        }
                        slideOutOfContainer(
                            direction,
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing),
                            targetOffset = { it / 8 },
                        ) + fadeOut(
                            animationSpec = tween(NAV_ANIM_DURATION, easing = FastOutSlowInEasing)
                        )
                    },
                    builder = Navs,
                )
            }
        }
    }
}

expect fun killCurrentProcess()
