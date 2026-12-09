package vip.mystery0.xhu.timetable.config.store

import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import vip.mystery0.xhu.timetable.config.ktor.ServerNeedLoginException
import vip.mystery0.xhu.timetable.model.UserInfo
import vip.mystery0.xhu.timetable.model.event.EventType
import vip.mystery0.xhu.timetable.repository.UserRepo
import vip.mystery0.xhu.timetable.utils.forceExit

object UserStore {
    private const val LOGGED_USER_LIST = "loggedUserList"
    private val accounts = StoredAccounts(
        readString = { Store.UserStore.getConfiguration(it, "") },
        writeString = { key, value ->
            if (value == null) Store.UserStore.removeConfiguration(key)
            else Store.UserStore.setConfiguration(key, value)
        },
        readIndex = { Store.UserStore.getConfiguration(LOGGED_USER_LIST, emptySet<String>()) },
        writeIndex = { Store.UserStore.setConfiguration(LOGGED_USER_LIST, it) },
    )
    private val autoLoginMutex = Mutex()

    suspend fun isLogin(): Boolean = getMainUser() != null
    suspend fun setMainUser(user: User) = setMainUser(user.studentId)
    suspend fun setMainUser(studentId: String) = accounts.setMainUser(studentId)
    suspend fun getMainUserId(): String? = accounts.getMainUserId()
    suspend fun mainUserId(): String = getMainUserId()!!
    suspend fun getMainUser(): User? = accounts.getMainUser()

    suspend fun mainUser(): User {
        val main = getMainUser()
        if (main != null) return main
        forceExit()
        throw NotImplementedError()
    }

    suspend fun getUserByStudentId(studentId: String): User? = accounts.getUserByStudentId(studentId)
    suspend fun userByStudentId(studentId: String): User = getUserByStudentId(studentId)!!
    suspend fun loggedUserList(): List<User> = accounts.loggedUserList()
    suspend fun login(user: User) = accounts.login(user)

    /** 返回登出的是否是主用户。 */
    suspend fun logout(studentId: String): Boolean = accounts.logout(studentId)
    suspend fun updateUser(user: User) = accounts.updateUser(user)

    suspend fun <R> User.withAutoLoginOnce(block: suspend (String) -> R): R =
        withContext(Dispatchers.Default) {
            try {
                return@withContext withContext(Dispatchers.IO) {
                    block(token)
                }
            } catch (_: ServerNeedLoginException) {
                Logger.i("server need login, auto login it")
                val sessionToken = autoLoginMutex.withLock {
                    val newUser = userByStudentId(studentId)
                    val updated = this@withAutoLoginOnce.token != newUser.token
                    if (!updated) {
                        //做一次登录
                        val loginResponse = UserRepo.doLogin(this@withAutoLoginOnce)
                        //获取用户信息
                        val userInfo = UserRepo.getUserInfo(loginResponse.sessionToken)
                        val user =
                            this@withAutoLoginOnce.copy(
                                token = loginResponse.sessionToken,
                                info = userInfo
                            )
                        updateUser(user)
                        loginResponse.sessionToken
                    } else {
                        newUser.token
                    }
                }
                return@withContext withContext(Dispatchers.IO) {
                    block(sessionToken)
                }
            }
        }
}

/** 账号实体、索引和主账号共用一把锁，避免修复操作覆盖同时发生的登录或登出。 */
internal class StoredAccounts(
    private val readString: (String) -> String,
    private val writeString: (String, String?) -> Unit,
    private val readIndex: () -> Set<String>,
    private val writeIndex: (Set<String>) -> Unit,
) {
    private companion object {
        const val MAIN_USER = "mainUser"
    }

    private val mutex = Mutex()
    private val logger = Logger.withTag("UserStore")
    private val userJson = Json {
        isLenient = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private suspend fun <T> access(block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block() }
    }

    private fun mainId(): String? = readString(MAIN_USER).ifBlank { null }

    private fun writeMainId(studentId: String?) {
        logger.i(if (studentId == null) "Clearing main account" else "Setting main account")
        writeString(MAIN_USER, studentId)
    }

    private fun indexedIds(): Set<String> = try {
        readIndex()
    } catch (_: SerializationException) {
        // 部分平台以 JSON 存储索引，损坏时仍可从主账号实体恢复。
        logger.w("Ignoring malformed account index")
        emptySet()
    }

    private fun readUser(studentId: String): User? {
        if (studentId.isBlank()) return null
        val json = readString("user_$studentId")
        if (json.isBlank()) return null
        return try {
            userJson.decodeFromString<User>(json).takeIf { it.studentId == studentId }
        } catch (_: SerializationException) {
            // 解码异常可能带有账号原文，因此只记录通用提示。
            logger.w("Ignoring malformed account record")
            null
        }
    }

    suspend fun getMainUserId(): String? = access { mainId() }

    suspend fun setMainUser(studentId: String): Unit = access {
        if (mainId() != studentId && readUser(studentId) != null) {
            writeMainId(studentId)
        }
    }

    suspend fun getUserByStudentId(studentId: String): User? = access { readUser(studentId) }

    suspend fun getMainUser(): User? = access {
        val id = mainId()
        id?.let(::readUser)?.let { return@access it }
        val replacement = indexedIds().firstNotNullOfOrNull(::readUser)
        if (id != replacement?.studentId) writeMainId(replacement?.studentId)
        replacement
    }

    suspend fun loggedUserList(): List<User> = access {
        val ids = indexedIds()
        val users = ids.mapNotNull(::readUser)
        val id = mainId()
        if (id == null || id in ids) return@access users
        val main = readUser(id) ?: return@access users
        // 已验证的主账号补回索引时，跳过用户列表变更事件。
        writeIndex(ids + id)
        users + main
    }

    suspend fun login(user: User) {
        logger.i("Logging in account")
        access<Unit> {
            writeString("user_${user.studentId}", userJson.encodeToString(user))
            val ids = indexedIds()
            if (user.studentId !in ids) writeIndex(ids + user.studentId)
            if (mainId()?.let(::readUser) == null) writeMainId(user.studentId)
        }
        EventBus.post(EventType.USER_LIST_CHANGED)
    }

    suspend fun logout(studentId: String): Boolean {
        logger.i("Logging out account")
        val wasMain = access {
            val isMain = studentId == mainId()
            // 先移除实体，即使写入中断，也不会根据残留的主账号指针恢复已登出的账号。
            writeString("user_$studentId", null)
            val ids = indexedIds()
            val remaining = ids - studentId
            if (studentId in ids) writeIndex(remaining)
            if (isMain) {
                val replacement = remaining.firstNotNullOfOrNull(::readUser)
                writeMainId(replacement?.studentId)
            }
            isMain
        }
        EventBus.post(EventType.USER_LIST_CHANGED)
        return wasMain
    }

    suspend fun updateUser(user: User): Unit = access {
        // 登出前发起的资料或令牌刷新可能在登出后返回。
        if (readUser(user.studentId) != null) {
            logger.i("Updating account")
            writeString("user_${user.studentId}", userJson.encodeToString(user))
        }
    }
}

@Serializable
data class User(
    //用户名
    val studentId: String,
    //密码
    val password: String,
    //token
    val token: String,
    //用户信息
    val info: UserInfo,
    //头像
    var profileImage: String? = null,
)
