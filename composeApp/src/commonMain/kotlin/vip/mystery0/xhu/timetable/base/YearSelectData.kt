package vip.mystery0.xhu.timetable.base

import androidx.compose.runtime.Immutable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import vip.mystery0.xhu.timetable.config.store.UserStore
import vip.mystery0.xhu.timetable.config.store.getConfigStore

@Immutable
data class YearSelect(
    val value: Int,
    override val title: String,
    override val selected: Boolean,
) : Selectable

internal fun buildYearSelectList(
    minGrade: Int?,
    termStartDate: LocalDate,
    nowYear: Int,
): List<YearSelect> {
    val minYear = minGrade ?: nowYear
    // 6 月前开学为春季（第2学期），对应上一年的学年；6 月及以后开学为秋季（第1学期），对应当年学年
    var maxYear =
        if (termStartDate.month < Month.JUNE) termStartDate.year - 1 else termStartDate.year
    if (maxYear < nowYear) {
        maxYear = nowYear
    }
    if (minYear > maxYear) {
        maxYear = minYear
    }
    return (minYear..maxYear).map {
        YearSelect(it, "${it}-${it + 1}学年", it == nowYear)
    }.reversed()
}

class YearSelectDataLoader : SelectDataLoader<YearSelect, Int>() {
    override suspend fun initSelect(): List<YearSelect> {
        val loggedUserList = UserStore.loggedUserList()
        val termStartDate = getConfigStore { termStartDate }
        val nowYear = getConfigStore { nowYear }
        val minGrade = loggedUserList.minByOrNull { it.info.xhuGrade }?.info?.xhuGrade
        return buildYearSelectList(minGrade, termStartDate, nowYear)
    }

    suspend fun getSelectedYear(): Int = getSelected()!!.value

    override fun valueId(value: YearSelect): Int = value.value

    override fun updateSelect(
        t: YearSelect,
        selected: Boolean
    ): YearSelect = t.copy(selected = selected)
}