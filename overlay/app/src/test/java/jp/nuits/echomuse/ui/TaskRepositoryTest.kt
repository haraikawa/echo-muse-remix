package jp.nuits.echomuse.ui

import java.time.LocalDateTime
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TaskRepositoryTest {
    private val now=LocalDateTime.parse("2026-12-20T12:00")
    private val date=now.toLocalDate()
    private val reply=JSONObject("""{"date":"2026-12-20","requestId":"google-123","events":[],"tasks":[{"id":"parent","title":"Google","subtasks":[{"id":"child","title":"sub"}]}]}""")
    private val day=MuseDashboard.merge(JSONObject(),reply,now)
    private val cloud=readDashboard(day,JSONObject(),now)
    private var raw="[]"
    private fun store()=LocalTaskRepository({raw},{raw=it})
    @Test fun isolatedOfflineStorage(){
        val local=store()
        assertTrue(local.snapshot(cloud,date).tasks.isEmpty())
        val id=local.edit(null,"端末のタスク",25,listOf("" to "A","" to "B"))
        val task=store().snapshot(cloud,date).tasks.single()
        assertEquals(id,task.id)
        assertEquals(25,task.minutes)
        assertEquals("Google",GoogleTasksRepository().snapshot(cloud,date).tasks.single().title)
        assertFalse(raw.contains("Google"))
        assertFalse(raw.contains("parent"))
        assertEquals(id,local.snapshot(cloud,date.plusDays(1)).tasks.single().id)
    }
    @Test fun childChangesAndCarry(){
        val local=store()
        val id=local.edit(null,"parent",10,listOf("" to "one","" to "one"))
        fun read()=local.snapshot(cloud,date).tasks.single()
        val task=read()
        local.apply(TaskRequest(task,task.subtasks.last(),date=date))
        assertFalse(read().done)
        assertEquals("1/2",read().progress)
        val sub=read().subtasks.last()
        local.edit(read(),"rename",20,listOf(sub.id to "new"))
        assertTrue(read().subtasks.single().done)
        local.apply(TaskRequest(read(),date=date))
        assertTrue(read().done)
        assertTrue(local.snapshot(cloud,date.plusDays(1)).tasks.isEmpty())
        local.apply(TaskRequest(read(),date=date))
        assertFalse(read().done)
        local.delete(id)
        assertTrue(local.snapshot(cloud,date).tasks.isEmpty())
    }
    @Test fun providerUnavailableDoesNotClear(){
        val result=MuseDashboard.merge(day,JSONObject("""{"date":"2026-12-20","requestId":"google-456","tasks":[],"taskStatus":"unavailable"}"""),now)
        val data=readDashboard(result,JSONObject(),now)
        assertTrue(data.taskFailed)
        assertEquals("google-456",data.taskRequest)
        assertEquals("parent",data.tasks.single().id)
        assertFalse(day.has("calendar"))
        assertTrue(GoogleTasksRepository().message(TaskRequest(),"abc").getString("requestId")=="google-abc")
    }
    @Test fun invalidFormNeverCommits(){
        assertTrue(runCatching {store().edit(null," ",0,emptyList())}.isFailure)
        assertTrue(runCatching {store().edit(null,"name",1441,emptyList())}.isFailure)
        assertEquals("[]",raw)
    }
}
