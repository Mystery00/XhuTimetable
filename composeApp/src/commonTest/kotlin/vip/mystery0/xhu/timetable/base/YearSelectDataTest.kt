package vip.mystery0.xhu.timetable.base

import kotlinx.datetime.LocalDate
import vip.mystery0.xhu.timetable.config.store.ConfigStore
import kotlin.test.Test
import kotlin.test.assertEquals

class YearSelectDataTest {
    @Test
    fun defaultAcademicYearAndTermMatchDefaultTermStartDate() {
        assertEquals(LocalDate(2026, 9, 7), ConfigStore.DEFAULT_TERM_START_DATE)
        assertEquals(2026, ConfigStore.defaultAcademicYear())
        assertEquals(1, ConfigStore.defaultTerm())
        assertEquals(2026, ConfigStore.defaultAcademicYear(LocalDate(2027, 3, 1)))
        assertEquals(2, ConfigStore.defaultTerm(LocalDate(2027, 3, 1)))
    }

    @Test
    fun fallSemesterUsesStartDateYearAsMaxYear() {
        val list = buildYearSelectList(
            minGrade = 2025,
            termStartDate = LocalDate(2026, 9, 7),
            nowYear = 2026,
        )
        assertEquals(
            listOf(
                YearSelect(2026, "2026-2027学年", true),
                YearSelect(2025, "2025-2026学年", false),
            ),
            list,
        )
    }

    @Test
    fun springSemesterUsesPreviousYearAsMaxYear() {
        val list = buildYearSelectList(
            minGrade = 2025,
            termStartDate = LocalDate(2027, 3, 1),
            nowYear = 2026,
        )
        assertEquals(
            listOf(
                YearSelect(2026, "2026-2027学年", true),
                YearSelect(2025, "2025-2026学年", false),
            ),
            list,
        )
    }
}
