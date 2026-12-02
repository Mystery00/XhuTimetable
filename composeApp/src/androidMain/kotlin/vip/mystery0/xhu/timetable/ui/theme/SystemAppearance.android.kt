package vip.mystery0.xhu.timetable.ui.theme

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

fun ComponentActivity.applyImmersiveEdgeToEdge(
    isDark: Boolean,
    backgroundColorArgb: Int? = null,
) {
    val resolvedBackgroundArgb = backgroundColorArgb
        ?: (if (isDark) DarkColorScheme.background else LightColorScheme.background).toArgb()
    val currentBackground = window.decorView.background
    if (currentBackground !is ColorDrawable || currentBackground.color != resolvedBackgroundArgb) {
        window.setBackgroundDrawable(ColorDrawable(resolvedBackgroundArgb))
    }

    val statusBarStyle = if (isDark) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    }
    val navigationBarStyle = if (isDark) {
        SystemBarStyle.dark(Color.TRANSPARENT)
    } else {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    }
    enableEdgeToEdge(
        statusBarStyle = statusBarStyle,
        navigationBarStyle = navigationBarStyle,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.isStatusBarContrastEnforced = false
        }
    }
}

fun ComponentActivity.applyInitialImmersiveEdgeToEdge() {
    val isSystemDark =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val mode = Theme.nightMode.value
    val isDark = when (mode) {
        NightMode.ON -> true
        NightMode.OFF -> false
        NightMode.AUTO, NightMode.MATERIAL_YOU -> isSystemDark
    }
    val backgroundColor = when {
        mode == NightMode.MATERIAL_YOU && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isSystemDark) dynamicDarkColorScheme(this).background else dynamicLightColorScheme(this).background
        }
        isDark -> DarkColorScheme.background
        else -> LightColorScheme.background
    }
    applyImmersiveEdgeToEdge(
        isDark = isDark,
        backgroundColorArgb = backgroundColor.toArgb(),
    )
}

@Composable
actual fun ApplyPlatformSystemAppearance(
    isDark: Boolean,
    backgroundColor: ComposeColor,
) {
    val context = LocalContext.current
    val backgroundColorArgb = backgroundColor.toArgb()
    SideEffect {
        context.findComponentActivity()?.applyImmersiveEdgeToEdge(
            isDark = isDark,
            backgroundColorArgb = backgroundColorArgb,
        )
    }
}

private tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
