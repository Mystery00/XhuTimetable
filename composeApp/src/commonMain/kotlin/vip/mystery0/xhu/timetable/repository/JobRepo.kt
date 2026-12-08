package vip.mystery0.xhu.timetable.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.koin.core.component.inject
import vip.mystery0.xhu.timetable.api.JobApi
import vip.mystery0.xhu.timetable.api.UserApi
import vip.mystery0.xhu.timetable.base.BaseDataRepo
import vip.mystery0.xhu.timetable.config.store.User
import vip.mystery0.xhu.timetable.config.store.UserStore.withAutoLoginOnce
import vip.mystery0.xhu.timetable.model.request.AutoScoreStartRequest
import vip.mystery0.xhu.timetable.model.request.ClientTestRequest
import vip.mystery0.xhu.timetable.model.response.AutoScoreStartResponse
import vip.mystery0.xhu.timetable.model.response.AutoScoreStatusResponse
import vip.mystery0.xhu.timetable.platform
import vip.mystery0.xhu.timetable.push.pushManager
import vip.mystery0.xhu.timetable.utils.encryptLoginPassword

object JobRepo : BaseDataRepo {
    private val jobApi: JobApi by inject()
    private val userApi: UserApi by inject()

    suspend fun startAutoScoreJob(): AutoScoreStartResponse = startAutoScoreJob(mainUser())

    internal suspend fun startAutoScoreJob(user: User): AutoScoreStartResponse {
        val registrationId = requireRegistrationId()
        val resp = withContext(Dispatchers.IO) { userApi.publicKey() }
        val (encryptPassword, clientPublicKey) = withContext(Dispatchers.Default) {
            encryptLoginPassword(user.password, resp.publicKey, resp.nonce)
        }
        val request = AutoScoreStartRequest(
            password = encryptPassword,
            publicKey = resp.publicKey,
            clientPublicKey = clientPublicKey,
            registrationId = registrationId,
            platform = platform().name,
        )
        return user.withAutoLoginOnce {
            jobApi.startAutoScoreJob(it, request = request)
        }
    }

    suspend fun stopAutoScoreJob() {
        mainUser().withAutoLoginOnce {
            jobApi.stopAutoScoreJob(it)
        }
    }

    suspend fun fetchAutoScoreJobStatus(): AutoScoreStatusResponse {
        return mainUser().withAutoLoginOnce {
            jobApi.getAutoScoreJobStatus(it)
        }
    }

    suspend fun startClientTestJob() = startClientTestJob(mainUser())

    internal suspend fun startClientTestJob(user: User) {
        val request = ClientTestRequest(registrationId = requireRegistrationId())
        user.withAutoLoginOnce {
            jobApi.startClientTestJob(it, request = request)
        }
    }

    private suspend fun requireRegistrationId(): String =
        pushManager.registrationId()?.takeIf { it.isNotBlank() }
            ?: pushManager.refreshRegistrationId()?.takeIf { it.isNotBlank() }
            ?: error("推送服务初始化失败，请稍后重试")
}
