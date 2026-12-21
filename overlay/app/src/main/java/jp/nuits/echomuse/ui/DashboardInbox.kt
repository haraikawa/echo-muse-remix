package jp.nuits.echomuse.ui

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** Delivery metadata belongs to the result, never to the action sent to Muse. */
internal object DashboardInbox {
    data class Delivery(val session:String,val sent:Long,val id:String,val push:Boolean,
                        val data:JSONObject)
    private fun reject(code:String):Nothing=throw DashboardWire.Rejected(code)
    private val names=mapOf("events" to "calendarStatus","tasks" to "taskStatus","goals" to "goalStatus")
    private val tokyo=ZoneId.of("Asia/Tokyo")
    fun decode(reply:JSONObject,expected:JSONObject?,bound:String?,voice:String?,code:String?,
               lastPush:Long,seen:Set<String>,now:Instant):Delivery{
        val key=reply.opt("requestId") as? String ?: reject("missing_request_id")
        val push=key.startsWith("push-")
        if(push){
            val uuid=key.removePrefix("push-")
            if(runCatching{ UUID.fromString(uuid).toString() }.getOrNull()!=uuid.lowercase())reject("expected_push_uuid")
            if(reply.opt("intent")!="dashboard.refresh" || expected!=null)reject("push_must_be_dashboard_refresh")
        }else if(expected==null)reject("unknown_request_id")
        val p=reply.optJSONObject("params") ?: reject("expected_params_object")
        val session=p.opt("sessionId") as? String ?: reject("missing_session_id")
        if(!session.matches(Regex("[A-Za-z0-9_:.@-]{1,256}")) || session==voice ||
            session.lowercase() in setOf("main","primary","default","null","undefined"))reject("expected_integration_side_chat")
        if(bound==null){
            if(!push || code==null || p.opt("pairingCode")!=code)reject("pair_from_echo_settings")
        }else{
            if(session!=bound)reject("wrong_session")
            if(p.has("pairingCode"))reject("omit_pairing_code")
        }
        val sent=try{java.time.OffsetDateTime.parse(p.get("sentAt") as String).toInstant().toEpochMilli()}catch(_:Exception){reject("expected_iso_sent_at")}
        val age=now.toEpochMilli()-sent
        if(age !in -60000L..600000L)reject("stale_delivery")
        if(push && (key in seen || sent<=lastPush))reject("duplicate_or_outdated_push")
        if(p.opt("date")!=now.atZone(tokyo).toLocalDate().toString())reject("expected_today_tokyo")
        val normalized=JSONObject(reply.toString())
        val data=normalized.getJSONObject("params")
        for(k in listOf("sessionId","sentAt","pairingCode"))data.remove(k)
        val request=if(push){
            val sections=names.filter {data.has(it.key) || data.has(it.value)}.keys
            if(sections.isEmpty() || bound==null && sections.none {data.has(it)})reject("missing_section")
            DashboardWire.request(DashboardIntent.REFRESH,key,JSONObject().put("sections",JSONArray(sections.toList())))
        }else requireNotNull(expected)
        if(request.opt("intent")!=reply.opt("intent"))reject("wrong_intent")
        val decoded=try{DashboardWire.decode(normalized,request)}catch(_:Exception){
            reject("invalid_fields_check_device_guide")
        }
        return Delivery(session,sent,key,push,decoded)
    }
}
