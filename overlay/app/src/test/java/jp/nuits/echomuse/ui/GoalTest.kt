package jp.nuits.echomuse.ui

import java.time.LocalDateTime
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*

class GoalTest {
    private val now=LocalDateTime.parse("2026-12-20T14:30")
    private fun merge(old:JSONObject,fields:String)=MuseDashboard.merge(old,JSONObject("""{"date":"2026-12-20",$fields}"""),now)
    @Test fun longGoalKeepsItsEnding(){
        val goal="長い目標".repeat(50)+"末尾"
        val day=merge(JSONObject(),""""goals":["$goal"]""")
        assertEquals(goal,readDashboard(day,JSONObject(),now).goals.single())
    }
    @Test fun keepSnapshot(){
        val day=merge(JSONObject(),""""tasks":[],"goals":["A","B"]""")
        val result=merge(merge(day,""" "events":[]"""),""""goalStatus":"unavailable","requestId":"abc"""".trim())
        val view=readDashboard(result,JSONObject(),now.plusDays(1))
        assertEquals(listOf("A","B"),view.goals)
        assertTrue(view.goalFailed)
        assertEquals("abc",view.goalRequest)
        assertTrue(result.has("googleTasks"))
        val cleared=readDashboard(merge(result,""""goals":[]"""),JSONObject(),now)
        assertTrue(cleared.goals.isEmpty())
        assertFalse(cleared.goalFailed)
    }
}
