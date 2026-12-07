package vip.mystery0.xhu.timetable.nativeui

import kotlinx.serialization.json.JsonObject
import vip.mystery0.xhu.timetable.model.response.ScoreResponse

internal fun scoreRows(scores: List<ScoreResponse>): List<JsonObject> = scores.mapIndexed { originalIndex, score ->
    displayItem(
        id = "score:$originalIndex", title = score.courseName,
        subtitle = "${score.courseType} · ${score.scoreType}", value = score.score.toString(),
        badge = score.scoreType, color = scoreColor(score.score), detail = score.scoreDescription,
        fields = listOf(
            detailField("credit", "学分", score.credit.toString()),
            detailField("gpa", "绩点", score.gpa.toString()),
            detailField("creditGpa", "学分绩点", score.creditGpa.toString()),
            detailField("courseNo", "课程编号", score.courseNo),
            detailField("teachingClassName", "教学班", score.teachingClassName),
            detailField("scoreDescription", "成绩说明", score.scoreDescription),
            detailField("courseType", "课程性质", score.courseType),
            detailField("scoreType", "成绩性质", score.scoreType),
        ),
    )
}

internal fun scoreColor(score: Double): String = when {
    score < 60 -> "#C94444"
    score >= 90 -> "#27834C"
    score >= 75 -> "#267D78"
    else -> "#B06B20"
}
