package vip.mystery0.xhu.timetable.viewmodel

import vip.mystery0.xhu.timetable.model.response.ScoreResponse
import kotlin.test.Test
import kotlin.test.assertEquals

class ScoreSortTest {
    private fun sampleScore(name: String, score: Double) = ScoreResponse(
        teachingClassName = "class-$name",
        courseNo = "no-$name",
        courseName = name,
        courseType = "必修",
        credit = 2.0,
        score = score,
        scoreDescription = "",
        gpa = 3.0,
        scoreType = "正常考试",
        creditGpa = 6.0,
    )

    @Test
    fun sortModeCyclesInExpectedOrder() {
        assertEquals(ScoreSortMode.SCORE_DESC, ScoreSortMode.DEFAULT.next())
        assertEquals(ScoreSortMode.SCORE_ASC, ScoreSortMode.SCORE_DESC.next())
        assertEquals(ScoreSortMode.DEFAULT, ScoreSortMode.SCORE_ASC.next())
    }

    @Test
    fun sortScoresDescAscAndDefaultPreserveTies() {
        val raw = listOf(
            ScoreDisplayItem(0, sampleScore("A", 83.1)),
            ScoreDisplayItem(1, sampleScore("B", 78.0)),
            ScoreDisplayItem(2, sampleScore("C", 87.0)),
            ScoreDisplayItem(3, sampleScore("D", 83.1)),
        )

        val desc = sortScoreItems(raw, ScoreSortMode.SCORE_DESC)
        assertEquals(listOf("C", "A", "D", "B"), desc.map { it.score.courseName })

        val asc = sortScoreItems(raw, ScoreSortMode.SCORE_ASC)
        assertEquals(listOf("B", "A", "D", "C"), asc.map { it.score.courseName })

        val defaultOrder = sortScoreItems(desc, ScoreSortMode.DEFAULT)
        assertEquals(listOf("A", "B", "C", "D"), defaultOrder.map { it.score.courseName })
    }
}
