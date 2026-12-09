package vip.mystery0.xhu.timetable.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalTime
import vip.mystery0.xhu.timetable.base.ComposeViewModel
import vip.mystery0.xhu.timetable.config.coroutine.safeLaunch
import vip.mystery0.xhu.timetable.config.store.getConfigStore
import vip.mystery0.xhu.timetable.config.store.setConfigStore
import vip.mystery0.xhu.timetable.config.toast.showShortToast
import vip.mystery0.xhu.timetable.model.entity.VersionChannel
import vip.mystery0.xhu.timetable.repository.StartRepo
import vip.mystery0.xhu.timetable.work.NotifySetter

actual class PlatformSettingsViewModel : ComposeViewModel() {
    private val _notifyTimeData = MutableStateFlow<LocalTime?>(null)
    val notifyTimeData: StateFlow<LocalTime?> = _notifyTimeData

    internal val updates = UpdateSettingsState(
        request = { forceBeta -> StartRepo.checkVersion(forceBeta) },
        saveChannel = { selected -> setConfigStore { versionChannel = selected } },
        notify = ::showShortToast,
    )

    init {
        viewModelScope.safeLaunch {
            updates.loadChannel { getConfigStore { versionChannel } }
            _notifyTimeData.value = getConfigStore { notifyTime }
        }
    }

    fun updateNotifyTime(time: LocalTime?) {
        viewModelScope.safeLaunch {
            setConfigStore { notifyTime = time }
            _notifyTimeData.value = getConfigStore { notifyTime }
            NotifySetter.setTrigger()
        }
    }

    fun updateVersionChannel(channel: VersionChannel) {
        viewModelScope.safeLaunch(Dispatchers.Main.immediate) { updates.changeChannel(channel) }
    }

    fun checkUpdate(forceBeta: Boolean) {
        viewModelScope.safeLaunch(Dispatchers.Main.immediate) { updates.check(forceBeta) }
    }
}
