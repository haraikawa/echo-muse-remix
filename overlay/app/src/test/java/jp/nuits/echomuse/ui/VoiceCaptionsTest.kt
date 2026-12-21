package jp.nuits.echomuse.ui
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VoiceCaptionsTest {
    private fun event()=JSONObject("""{"type":"event","event":"message.user","payload":{"message_id":"a","session_id":"side","display_text":"これ何？"}}""")
    @Test fun eitherOrderOnce(){
        for(first in listOf(true,false)){
            val out=mutableListOf<String>()
            val c=VoiceCaptions("side"){out.add(it)}
            if(first)c.turn("a")
            c.row(event());c.turn("a");c.row(event());c.turn("a")
            assertEquals(listOf("これ何？"),out)
        }
    }
    @Test fun rejectOtherSources(){
        val c=VoiceCaptions("side"){fail()}
        c.turn("a")
        c.row(event().put("session_id","main"))
        c.row(event().put("event","message.assistant"))
        c.row(event().apply{getJSONObject("payload").put("message_id","other")})
        c.row(event().apply{getJSONObject("payload").put("role","assistant")})
    }
}
