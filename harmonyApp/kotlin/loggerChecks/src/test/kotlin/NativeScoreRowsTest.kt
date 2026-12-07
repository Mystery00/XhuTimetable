import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import vip.mystery0.xhu.timetable.model.response.ScoreResponse
import vip.mystery0.xhu.timetable.nativeui.scoreRows
import kotlin.test.Test
import kotlin.test.assertEquals

class NativeScoreRowsTest {
    @Test
    fun duplicateCourseRecordsKeepTheirOwnKeyScoreAndCreditGpa() {
        val first = ScoreResponse("一班", "M101", "数学", "必修", 2.0, 75.0, "", 2.5, "正常", 5.0)
        val second = first.copy(score = 90.0, gpa = 4.0, creditGpa = 8.0)
        val rows = scoreRows(listOf(first, second, first))

        assertEquals(listOf("score:0", "score:1", "score:2"), rows.map { it.getValue("id").jsonPrimitive.content })
        assertEquals(listOf("75.0", "90.0", "75.0"), rows.map { it.getValue("value").jsonPrimitive.content })
        assertEquals(listOf("5.0", "8.0", "5.0"), rows.map { row ->
            row.getValue("fields").jsonArray.map { it.jsonObject }
                .single { it.getValue("key").jsonPrimitive.content == "creditGpa" }
                .getValue("value").jsonPrimitive.content
        })
    }
}
