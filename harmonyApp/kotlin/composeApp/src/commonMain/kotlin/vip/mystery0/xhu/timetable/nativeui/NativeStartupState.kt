package vip.mystery0.xhu.timetable.nativeui

internal enum class StartupPhase(val value: String) {
    PRIVACY("privacy"), LOADING("loading"), READY("ready"), ERROR("error"),
}

internal data class NativeStartupState(
    val phase: StartupPhase = StartupPhase.PRIVACY,
    val error: String = "",
    val retrying: Boolean = false,
) {
    val canShowTermAlert: Boolean
        get() = !retrying && (phase == StartupPhase.READY || phase == StartupPhase.ERROR)

    val canRetry: Boolean
        get() = canShowTermAlert && error.isNotEmpty()

    // 已进入本地课表的用户可以在首页重试，无需离开当前页面。
    fun begin(): NativeStartupState = if (phase == StartupPhase.READY) {
        copy(retrying = true)
    } else {
        NativeStartupState(StartupPhase.LOADING)
    }

    fun finish(failure: String, hasLocalSession: Boolean): NativeStartupState {
        val phase = if (failure.isEmpty() || hasLocalSession) StartupPhase.READY else StartupPhase.ERROR
        return NativeStartupState(phase, failure)
    }
}
