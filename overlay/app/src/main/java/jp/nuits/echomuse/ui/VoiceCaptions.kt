package jp.nuits.echomuse.ui

import org.json.JSONObject
import jp.nuits.muse.protocol.LinkSession
import jp.nuits.muse.protocol.subscribeChat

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
        session.subscribeChat(thread){row(it)}
    }
}
