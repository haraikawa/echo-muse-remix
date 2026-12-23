package jp.nuits.echomuse.service

import jp.nuits.muse.protocol.Command
import jp.nuits.muse.protocol.CommandFailure
import jp.nuits.muse.protocol.JsonType
import jp.nuits.muse.protocol.Parameter
import org.json.JSONObject

internal fun remixCommands(
    specs: Map<String,JSONObject>,
    owned: () -> Boolean,
    invoke: suspend (String, JSONObject) -> JSONObject
): List<Command> = specs.map { (name,spec) ->
    fun fields(key:String):Map<String,Parameter>{
        val schema=spec.getJSONObject(key)
        return schema.keys().asSequence().associateWith {
            val f=schema.getJSONObject(it)
            Parameter(JsonType.valueOf(f.getString("type").uppercase()), f.getString("description"))
        }
    }
    Command(name,spec.getString("description"),required=fields("required"),optional=fields("optional")) { args ->
        if(!owned())throw CommandFailure("unpaired","unpaired")
        val result=invoke(name,args)
        if(!owned())throw CommandFailure("unpaired","unpaired")
        unwrapResult(result)
    }
}

internal fun unwrapResult(result:JSONObject):JSONObject {
    if(result.opt("ok")==true)return result.optJSONObject("payload") ?: JSONObject()
    val reason=result.optString("error","command_failed")
    val detail=runCatching { JSONObject(reason) }.getOrNull()
    val code=(detail?.optString("code") ?: reason).takeIf { it.matches(Regex("[a-z_]{1,64}")) } ?: "command_failed"
    val message=detail?.optString("reason")?.takeIf { it.matches(Regex("[a-z_]{1,96}")) } ?: code
    throw CommandFailure(code,message)
}

internal fun dashboardAccepted(status:Int, ack:JSONObject?, expected:String):Boolean {
    if(status !in 200..299 || ack==null || expected.isBlank())return false
    if(ack.opt("ok")==false || !ack.isNull("error"))return false
    val receipt=ack.optJSONObject("result") ?: ack
    return receipt.opt("session_id")==expected && receipt.opt("is_thread")==true &&
        receipt.opt("ok")!=false && receipt.isNull("error")
}
