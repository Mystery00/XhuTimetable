package vip.mystery0.xhu.timetable.ui.theme

enum class BottomBarStyle(
    val value: Int,
    val title: String,
    val subtitle: String,
) {
    CLASSIC(0, "默认样式", "经典贴底导航栏"),
    FLOATING(1, "悬浮底栏", "悬浮胶囊样式与背景模糊"),
    FLOATING_GLASS(2, "悬浮液态玻璃", "悬浮胶囊与液态玻璃效果"),
    ;

    companion object {
        fun parse(value: Int): BottomBarStyle =
            entries.firstOrNull { it.value == value } ?: CLASSIC

        fun parseName(name: String): BottomBarStyle =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: CLASSIC
    }
}

expect fun supportedBottomBarStyles(): List<BottomBarStyle>

fun BottomBarStyle.isSupportedOnCurrentPlatform(): Boolean =
    this in supportedBottomBarStyles()

fun BottomBarStyle.coerceSupported(): BottomBarStyle =
    if (isSupportedOnCurrentPlatform()) this else BottomBarStyle.CLASSIC
