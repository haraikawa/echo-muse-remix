package jp.nuits.echomuse.ui

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import jp.nuits.echomuse.protocol.LinkSession
import jp.nuits.echomuse.protocol.NoiseHeader

/** Only live user rows with a submission id announced by this exact audio call. */
internal class VoiceCaptions(private val thread:String,private val emit:(String)->Unit){
    private val turns=linkedSetOf<String>()
    private val messages=linkedMapOf<String,String>()
    private val used=mutableSetOf<String>()

    @Synchronized fun turn(id:String){
        if(id.length !in 1..512 || id in used)return
        turns.add(id)
        if(turns.size>10)turns.remove(turns.first())
        match(id)
    }
    @Synchronized fun row(e:JSONObject){
        if(e.opt("type")!="event" || e.opt("event")!="message.user")return
        val p=e.optJSONObject("payload") ?: return
        if(p.has("role") && p.opt("role")!="user")return
        for(o in listOf(p,e))if(o.has("session_id") && o.opt("session_id")!=thread)return
        if(p.opt("display_text_ready")==false)return
        val id=(p.opt("message_id") ?: e.opt("message_id") ?: p.opt("id")) as? String ?: return
        if(id.length !in 1..512 || id in used)return
        val text=listOf("display_text","content","text").firstNotNullOfOrNull {p.opt(it) as? String} ?: return
        if(text.isBlank() || text.length>1024)return
        messages[id]=text
        if(messages.size>10)messages.remove(messages.keys.first())
        match(id)
    }
    private fun match(id:String){
        if(id !in turns)return
        val text=messages.remove(id) ?: return
        turns.remove(id)
        used.add(id)
        emit(text)
    }
    suspend fun subscribe(session:LinkSession){
        val stream=session.openStreamRequest("POST","/chat/subscribe",
            headers=listOf(NoiseHeader("Content-Type","application/json"),NoiseHeader("Accept","application/x-ndjson")))
        try{
            stream.sendBody(JSONObject().put("session_id",thread).toString().toByteArray(),true)
            stream.waitResponse()
            android.util.Log.i("EchoMuse","Caption subscription ready")
            val line=ByteArrayOutputStream()
            while(true){
                val chunk=stream.readChunk() ?: break
                for(c in chunk){
                    if(c.toInt()==10){
                        if(line.size()>0)runCatching {JSONObject(line.toString("UTF-8"))}.getOrNull()?.let {row(it)}
                        line.reset()
                    }else{
                        if(line.size()>=262144)return
                        line.write(c.toInt())
                    }
                }
            }
        }finally{kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable){stream.close()}}
    }
}
