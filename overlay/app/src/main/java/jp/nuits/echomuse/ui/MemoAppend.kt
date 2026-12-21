package jp.nuits.echomuse.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

internal object MemoAppend {
    private var lastVoiceBody:String?=null
    private var lastVoiceText:String?=null
    const val LIMIT=8000
    fun merged(old:String,raw:String):String{
        val text=raw.replace("\r\n","\n").filter {it=='\n' || !it.isISOControl()}.trim()
        require(text.length in 1..1000)
        val result=old+(if(old.isEmpty() || old.endsWith('\n'))"" else "\n")+text
        require(result.length<=LIMIT)
        return result
    }

    // Serialize with keyboard edits. The command never returns the note contents.
    fun execute(context:Context,params:JSONObject):JSONObject {
        val job=FutureTask {
            val prefs=context.getSharedPreferences("quick-memo",0)
            val old=prefs.getString("body","").orEmpty()
            val value=merged(old,params.get("text") as String)
            val now=System.currentTimeMillis()
            val repeat=old==lastVoiceBody &&
                params.getString("text")==lastVoiceText &&
                now-prefs.getLong("lastVoiceAt",0) in 0..15000
            if(!repeat){
                prefs.edit().putString("body",value).putLong("lastVoiceAt",now).apply()
                lastVoiceBody=value
                lastVoiceText=params.getString("text")
            }
            JSONObject().put("ok",true).put("payload",JSONObject().put("status",if(repeat)"already appended" else "appended"))
        }
        return try{
            if(Looper.myLooper()==Looper.getMainLooper())job.run() else Handler(Looper.getMainLooper()).post(job)
            job.get(5,TimeUnit.SECONDS)
        }catch(_:Exception){
            job.cancel(false)
            JSONObject().put("ok",false).put("error","Cannot confirm save. Check Echo memo and available space. Do not retry automatically.")
        }
    }
}
