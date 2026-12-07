package vip.mystery0.xhu.timetable.nativeui

import kotlinx.serialization.json.*
import org.koin.core.component.inject
import vip.mystery0.xhu.timetable.api.CalendarApi
import vip.mystery0.xhu.timetable.base.BaseDataRepo
import vip.mystery0.xhu.timetable.config.store.User
import vip.mystery0.xhu.timetable.config.store.UserStore
import vip.mystery0.xhu.timetable.config.store.UserStore.withAutoLoginOnce
import vip.mystery0.xhu.timetable.config.store.getConfigStore
import vip.mystery0.xhu.timetable.model.CalendarAccount

internal object NativeCalendarExport : BaseDataRepo {
    private val api: CalendarApi by inject()

    private fun account(user: User): CalendarAccount = CalendarAccount.byAccount(user.studentId, user.info.name)

    suspend fun options(): JsonObject {
        val main = UserStore.getMainUserId()
        return buildJsonObject {
            put("selected", main)
            put("accounts", JsonArray(UserStore.loggedUserList().map { user ->
                val calendar = account(user)
                buildJsonObject {
                    put("studentId", user.studentId)
                    put("studentName", user.info.name)
                    put("accountName", calendar.generateAccountName())
                    put("displayName", calendar.displayName)
                    put("color", "#" + calendar.color.nativeHex().takeLast(6))
                }
            }))
        }
    }

    suspend fun events(params: JsonObject): JsonArray {
        val user = UserStore.getUserByStudentId(params.text("studentId")) ?: error("所选账号已退出")
        val year = getConfigStore { nowYear }
        val term = getConfigStore { nowTerm }
        require(account(user).generateAccountName() == params.text("accountName")) { "学期已变化，请重新选择导出账号" }
        checkForceLoadFromCloud(true)
        val events = user.withAutoLoginOnce { token ->
            api.exportCalendarEventList(token, year, term, params.flag("includeCustomCourse"), params.flag("includeCustomThing"))
        }
        return JsonArray(events.map {
            calendarEventPayload(it.title, it.startTime, it.endTime, it.location, it.description, it.allDay, it.attenders)
        })
    }
}
