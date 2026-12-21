package jp.nuits.echomuse.ui

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import java.time.LocalDateTime

class DashboardRepositoryTest {
    @Test fun independentSubtasksAndLegacyUpdates(){
        fun merge(day:JSONObject,children:String)=MuseDashboard.merge(day,
            JSONObject("""{"date":"2026-12-20","tasks":[{"title":"parent","done":false$children}]}"""),now)
        val first=merge(payload,""","subtasks":[{"title":"A","completed":true},{"title":"B","done":false}]""")
        fun task(day:JSONObject)=readDashboard(day,JSONObject(),now).tasks.single()
        assertEquals("1/2",task(first).progress)
        assertFalse(task(first).done)
        assertEquals("前回 1/2",task(merge(first,"")).progress)
        assertTrue(task(merge(first,""","subtasks":[]""")).subtasks.isEmpty())
        assertFalse(task(merge(first,""","subtasks":[{"title":"A","done":true}]""")).done)
    }
    private val now = LocalDateTime.of(2026,12,20,10,0,59)
    private val payload=JSONObject("""{"calendar":{"date":"2026-12-20","time":"09:00","items":[
        {"title":"ongoing","start":"2026-12-20T09:00","end":"2026-12-20T10:01"},
        {"title":"next","start":"2026-12-20T13:30","end":"2026-12-20T14:30"},
        {"title":"all","start":"2026-12-20T00:00","end":"2026-12-21T00:00","allDay":true}]},
        "googleTasks":{"date":"2026-12-20","time":"09:10","items":[{"title":"one"},{"title":"two","done":true}]}}""")

    @Test fun currentMinuteStillVisible() {
        val data = readDashboard(payload,JSONObject(),now)
        assertEquals(3, data.upcoming(now).size)
        assertEquals("ongoing", data.upcoming(now).first().title)
        assertEquals(13, data.upcoming(now.plusSeconds(1)).first().start.hour)
        assertTrue(data.upcoming(now.withHour(23)).single().allDay)
        assertTrue(data.upcoming(now.plusDays(1)).isEmpty())
    }

    @Test fun readOnlyToday() {
        val data=readDashboard(payload,JSONObject(),now)
        assertEquals("one",data.tasks.single{!it.done}.title)
        assertEquals("09:10",data.tasksAsOf)
        assertNull(data.temperature)
        val tomorrow=readDashboard(payload,JSONObject(),now.plusDays(1))
        assertTrue(tomorrow.tasks.isEmpty() && tomorrow.events.isEmpty())
    }
    @Test fun weatherCodes(){
        assertEquals("雪",weatherLabel(85))
        assertEquals("雨",weatherLabel(61))
        assertEquals("晴れ",weatherLabel(1))
        assertEquals("雷雨",weatherLabel(95))
    }
    @Test fun partialMuseUpdateKeepsOtherSource(){
        val incoming=JSONObject("""{"date":"2026-12-20","tasks":[{"title":"read","minutes":20}]}""")
        val day=MuseDashboard.merge(payload,incoming,now)
        val screen=readDashboard(day,JSONObject(),now)
        assertEquals(3,screen.events.size)
        assertEquals("read",screen.tasks.single().title)
        assertEquals("10:00",screen.tasksAsOf)
    }
    @Test fun atomicWriteAndRead(){
        val dir=java.nio.file.Files.createTempDirectory("muse-test").toFile()
        val valid="""{"date":"2026-12-20","events":[{"title":"all","start":"00:00","end":"24:00"}],"tasks":[]}"""
        try {
            MuseDashboard.receive(dir,valid,now)
            assertTrue(runCatching{MuseDashboard.receive(dir,valid.replace("24:00","00:00"),now)}.isFailure)
            assertTrue(runCatching{MuseDashboard.receive(dir,valid,now.plusDays(1))}.isFailure)
            assertTrue(LocalDashboard(dir).snapshot(now).events.single().allDay)
        } finally {
            java.io.File(dir,"desk-day.json").delete()
            dir.delete()
        }
    }
}
