package jp.nuits.echomuse.ui

import org.json.JSONObject
import java.time.Instant
import org.junit.Test
import org.junit.Assert.*

class DashboardInboxTest {
    private val now=Instant.parse("2026-12-20T16:00:00Z")
    private val id="push-00000000-0000-4000-8000-000000000001"
    private fun packet()=JSONObject().put("intent","dashboard.refresh").put("requestId",id)
        .put("params",JSONObject("""{"date":"2026-12-21","sessionId":"side-1","sentAt":"2026-12-21T01:00:00+09:00","goals":["test"]}"""))
    private fun receive(r:JSONObject,bound:String?="side-1",expected:JSONObject?=null,last:Long=0,seen:Set<String> = emptySet())=
        DashboardInbox.decode(r,expected,bound,"voice-1","000012",last,seen,now)
    private fun reject(f:()->Unit){assertTrue(runCatching(f).exceptionOrNull() is DashboardWire.Rejected)}
    @Test fun initial(){
        val r=packet()
        reject{receive(r,null)}
        r.getJSONObject("params").put("pairingCode","000012")
        val first=receive(r,null)
        assertTrue(first.push)
        assertFalse(first.data.has("pairingCode"))
        assertFalse(first.data.has("sessionId"))
        reject{receive(r)}
        r.getJSONObject("params").put("pairingCode",12)
        reject{receive(r,null)}
    }
    @Test fun updates(){
        val p=receive(packet())
        assertEquals(id,p.data.getString("requestId"))
        reject{receive(packet(),last=now.toEpochMilli())}
        reject{receive(packet(),seen=setOf(id))}
        reject{receive(packet(),"other")}
        reject{receive(packet().put("intent","tasks.toggle"))}
        reject{receive(packet().put("requestId","not-a-push"))}
    }
    @Test fun invalid(){
        for((key,value) in mapOf("sessionId" to "voice-1","sentAt" to "2026-12-20T15:00:00Z","date" to "2026-12-20","tasks" to true,"other" to 1)){
            val r=packet()
            r.getJSONObject("params").put(key,value)
            reject{receive(r)}
        }
    }
    @Test fun manual(){
        val r=packet().put("intent","goals.list").put("requestId","test-1")
        val e=DashboardWire.request(DashboardIntent.GOALS,"test-1")
        assertFalse(receive(r,expected=e).push)
        reject{receive(r,expected=null)}
        reject{receive(r,null,e)}
        reject{receive(r.put("requestId","other"),expected=e)}
    }
    @Test fun full(){
        val r=packet()
        r.getJSONObject("params").put("events",org.json.JSONArray("""[{"title":"test","start":"10:00","end":"11:00"}]"""))
            .put("tasks",org.json.JSONArray("""[{"title":"test","id":"T1","done":false,"minutes":20,"subtasks":[]}]"""))
        val result=MuseDashboard.merge(JSONObject(),receive(r).data,java.time.LocalDateTime.parse("2026-12-21T01:00:00"))
        val dashboard=readDashboard(result,JSONObject(),java.time.LocalDateTime.parse("2026-12-21T01:00:00"))
        assertEquals("T1",dashboard.tasks.single().id)
        val local=LocalTaskRepository({"[]"}, {fail("remote updated local tasks")})
        assertTrue(local.snapshot(dashboard,java.time.LocalDate.parse("2026-12-21")).tasks.isEmpty())
        for(section in listOf("calendar","googleTasks","tracking"))assertEquals(1,result.getJSONObject(section).getJSONArray("items").length())
    }
}
