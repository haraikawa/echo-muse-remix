package jp.nuits.echomuse.ui

import java.time.LocalDateTime
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CalendarRefreshTest {
    private val now=LocalDateTime.parse("2026-12-20T15:00")
    private val old=MuseDashboard.merge(JSONObject(),JSONObject("""{"date":"2026-12-20","tasks":[{"title":"T"}],"goals":["G"],"events":[{"start":"10:00","end":"11:00","title":"A"}]}"""),now.minusHours(1))
    private fun refresh(fields:String)=readDashboard(MuseDashboard.merge(old,
        JSONObject("""{"date":"2026-12-20","requestId":"r",$fields}"""),now),JSONObject(),now)
    @Test fun unavailableRetainsSchedule(){
        val data=refresh(""""calendarStatus":"unavailable","events":[]""")
        assertTrue(data.calendarFailed)
        assertEquals("A",data.events.single().title)
        assertEquals("14:00",data.calendarAsOf)
        assertEquals("r",data.calendarRequest)
    }
    @Test fun calendarRequestIgnoresOtherSections(){
        val input=JSONObject("""{"date":"2026-12-20","requestId":"calendar-123","events":[],"tasks":[],"goals":[]}""")
        val data=readDashboard(MuseDashboard.merge(old,input,now),JSONObject(),now)
        assertEquals("T",data.tasks.single().title)
        assertEquals("G",data.goals.single())
        assertTrue(data.events.isEmpty())
        assertEquals("calendar-123",data.calendarRequest)
    }
    @Test fun calendarOnly(){
        val data=refresh(""""events":[{"title":"B","start":"00:00","end":"24:00"}]""")
        assertEquals("15:00",data.calendarAsOf)
        assertEquals("T",data.tasks.single().title)
        assertEquals("G",data.goals.single())
        assertTrue(data.events.single().allDay)
        assertFalse(data.calendarFailed)
        assertTrue(refresh(""""events":[]""").events.isEmpty())
    }
}
