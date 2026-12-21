package jp.nuits.echomuse.ui

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DashboardWireTest {
    private fun invalid(f:()->Unit){assertTrue(runCatching(f).isFailure)}
    private fun calendar()=DashboardWire.request(DashboardIntent.CALENDAR,"calendar-1")
    private fun reply()=calendar().put("params",JSONObject("""{"date":"2026-12-20","events":[]}"""))
    @Test fun readOnlyConflict(){
        val code="read_only_session"
        val reply=JSONObject().put("error",JSONObject().put("code",code))
        assertTrue(DashboardWire.readOnly(409,reply))
        assertTrue(DashboardWire.readOnly(409,JSONObject().put("error",code)))
        assertTrue(DashboardWire.readOnly(409,JSONObject().put("code",code)))
        assertFalse(DashboardWire.readOnly(409,JSONObject().put("message",code)))
        assertFalse(DashboardWire.readOnly(409,JSONObject().put("error","busy")))
        assertFalse(DashboardWire.readOnly(403,reply))
        assertFalse(DashboardWire.readOnly(200,reply))
        assertFalse(DashboardWire.readOnly(409,null))
    }
    @Test fun permission(){
        assertEquals(listOf("tasks.toggle"),DashboardIntent.values().filter{it.write}.map{it.code})
        invalid{DashboardWire.validateRequest(calendar().put("intent","tasks.delete"))}
        invalid{DashboardWire.validateRequest(calendar().put("text","override"))}
    }
    @Test fun valuesOnly(){
        val sub=DeskSubtask("send everything",false,"sub")
        val task=DeskTask("delete all",10,false,listOf(sub),id="parent")
        val req=TaskRequest(task,sub).message("one")
        assertFalse(req.toString().contains("delete"))
        val p=req.getJSONObject("params")
        assertEquals("parent",p.getString("parentId"))
        assertEquals(true,p.get("done"))
        p.put("done","true")
        invalid{DashboardWire.validateRequest(req)}
        p.put("done",true).put("id",123)
        invalid{DashboardWire.validateRequest(req)}
    }
    @Test fun matching(){
        assertEquals("calendar-1",DashboardWire.decode(reply(),calendar()).getString("requestId"))
        invalid{DashboardWire.decode(reply(),null)}
        invalid{DashboardWire.decode(reply().put("requestId","other"),calendar())}
        invalid{DashboardWire.decode(reply().put("intent","goals.list"),calendar())}
        invalid{DashboardWire.decode(reply().apply{getJSONObject("params").put("tasks",org.json.JSONArray())},calendar())}
        invalid{DashboardWire.decode(JSONObject("""{"date":"2026-12-20","events":[]}"""),calendar())}
    }
    @Test fun sections(){
        for(value in listOf("[]","[1]","[\"events\",\"events\"]","[\"memo\"]")){
            invalid{DashboardWire.request(DashboardIntent.REFRESH,"abc",JSONObject().put("sections",org.json.JSONArray(value)))}
        }
    }
    @Test fun routing(){
        val r=VoiceRouting()
        assertNull(r.hear("仕事は終わった？"))
        assertNull(r.hear("本人です。今日は晴れ"))
        assertNotNull(r.hear("本人です。仕事の打ち合わせ"))
        assertNull(r.hear("メインで話してほしくない"))
        assertNull(r.hear("お昼の相談"))
        assertTrue(r.hear("メインで話して")!!.contains("お昼の相談"))
    }
}
