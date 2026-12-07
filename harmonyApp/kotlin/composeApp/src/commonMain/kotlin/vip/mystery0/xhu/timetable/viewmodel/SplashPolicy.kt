package vip.mystery0.xhu.timetable.viewmodel

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

internal object SplashPolicy {
    fun shouldRefresh(hasManifest: Boolean, hasDirectory: Boolean) = hasManifest || hasDirectory
    fun visible(start: Long, end: Long, seconds: Int, now: Long) = seconds > 0 && now in start..end
    fun hideUntil(today: LocalDate) = today.plus(7, DateTimeUnit.DAY)
    fun hidden(today: LocalDate, until: LocalDate) = today < until

    fun extension(url: String): String {
        val leaf = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return leaf.substringAfterLast('.', "").takeIf { it.matches(Regex("[a-zA-Z0-9]{1,8}")) } ?: "img"
    }
}
