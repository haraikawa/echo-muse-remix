package jp.nuits.echomuse.ui

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import java.time.LocalDateTime

class TaskActionsTest {
    private val sub=DeskSubtask("子",false,"s")
    private val task=DeskTask("テストタスク",10,false,listOf(sub),id="p")
    @Test fun independent(){
        val child=TaskRequest(task,sub)
        val parent=TaskRequest(task)
        val rows=listOf(task.copy(subtasks=listOf(sub.copy(done=true))))
        assertTrue(child.matches(rows))
        assertFalse(parent.matches(rows))
        assertFalse(child.matches(listOf(rows.single().copy(previous=true))))
        assertFalse(child.matches(listOf(rows.single().copy(id="q"))))
        assertTrue(TaskRequest(task.copy(done=true)).matches(rows))
    }
    @Test fun ambiguity(){
        val bare=task.copy(id="")
        assertFalse(bare.uniqueIn(listOf(task,task.copy(id="other"))))
        assertFalse(TaskRequest(bare).matches(List(2){bare.copy(done=true)}))
    }
    @Test fun clock(){
        val c=FocusClock("task",1000,5000)
        assertEquals(6000L,c.restore(true,2000).elapsed(2000))
        assertEquals("",c.restore(false,5000).key)
        assertEquals("",c.restore(true,20).key)
    }
    @Test fun requiresStableId(){
        assertTrue(runCatching {TaskRequest(task.copy(id="")).message("id")}.isFailure)
        assertTrue(runCatching {TaskRequest(task,sub.copy(id="")).message("id")}.isFailure)
    }
    @Test fun snapshot(){
        val now=LocalDateTime.parse("2026-12-20T12:00")
        val result=MuseDashboard.merge(JSONObject(),JSONObject("""{"date":"2026-12-20","requestId":"r","tasks":[{"title":"テストタスク","id":"p","minutes":10,"subtasks":[{"title":"子","id":"s","done":false}]}]}"""),now)
        assertEquals("r",result.getJSONObject("googleTasks").getString("requestId"))
        assertEquals(task,readDashboard(result,JSONObject(),now).tasks.single())
    }
}
