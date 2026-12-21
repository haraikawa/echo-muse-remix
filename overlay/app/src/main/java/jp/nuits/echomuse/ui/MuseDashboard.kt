package jp.nuits.echomuse.ui

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Receives a display snapshot only. No URLs, credentials or commands are executed. */
internal object MuseDashboard {
    private val fmt=DateTimeFormatter.ofPattern("HH:mm")
    private fun title(o:JSONObject,limit:Int=160):String {
        val text=o.get("title") as String
        return text.replace(Regex("[\\p{Cc}\\p{Cf}]")," ").trim().take(limit).also {require(it.isNotEmpty())}
    }

    private fun id(item:JSONObject)=item.optString("id").takeIf { it.matches(Regex("[A-Za-z0-9_:-]{1,128}")) && it!="null" }.orEmpty()

    private fun scoped(input:JSONObject):JSONObject {
        if(input.optString("requestId").startsWith("google-")){
            val reply=JSONObject()
            for(key in listOf("date","requestId","tasks","taskStatus"))
                if(input.has(key))reply.put(key,input.get(key))
            if(reply.optString("taskStatus")=="unavailable")reply.remove("tasks")
            return reply
        }
        if(!input.optString("requestId").startsWith("calendar-"))return input
        val calendar=JSONObject()
        for(key in listOf("date","requestId","events","calendarStatus"))
            if(input.has(key))calendar.put(key,input.get(key))
        return calendar
    }
    fun merge(old:JSONObject, incoming:JSONObject, now:LocalDateTime):JSONObject =
        mergeSnapshot(old,scoped(incoming),now)

    private fun mergeSnapshot(old:JSONObject,incoming:JSONObject,now:LocalDateTime):JSONObject {
        val date=now.toLocalDate()
        require(incoming.getString("date")==date.toString())
        val unavailable=incoming.optString("calendarStatus")=="unavailable"
        require(incoming.optString("taskStatus")=="unavailable" || unavailable || incoming.has("events") || incoming.has("tasks") || incoming.has("goals") || incoming.optString("goalStatus")=="unavailable")
        val next=JSONObject(old.toString())
        if(incoming.has("goals") || incoming.optString("goalStatus")=="unavailable"){
            val tracking=next.optJSONObject("tracking") ?: JSONObject()
            if(incoming.has("goals")){
                val rows=incoming.getJSONArray("goals")
                require(rows.length()<=100)
                val items=JSONArray()
                for(i in 0 until rows.length()){
                    val entry=rows.get(i)
                    items.put(title(if(entry is JSONObject)entry else JSONObject().put("title",entry),limit=65536))
                }
                tracking.put("items",items).put("stamp",date.toString()+" "+now.format(fmt))
            }
            tracking.put("failed",!incoming.has("goals")).put("requestId",incoming.optString("requestId").take(64))
            next.put("tracking",tracking)
        }
        fun section(key:String,convert:(JSONObject)->JSONObject):JSONObject {
            val rows=incoming.getJSONArray(key)
            require(rows.length()<=200)
            val items=JSONArray()
            for(i in 0 until rows.length()) items.put(convert(rows.getJSONObject(i)))
            return JSONObject().put("date",date.toString()).put("time",now.format(fmt))
                .put("items",items).put("source","Muse")
        }
        if(incoming.has("events") || unavailable){
            next.put("calendarReply",JSONObject().put("requestId",incoming.optString("requestId").take(64))
                .put("date",date.toString()).put("failed",unavailable))
        }
        if(incoming.has("events") && !unavailable) next.put("calendar",section("events"){ item ->
            val start=date.atTime(LocalTime.parse(item.getString("start")))
            val end=if(item.getString("end")=="24:00") date.plusDays(1).atStartOfDay()
                else date.atTime(LocalTime.parse(item.getString("end")))
            require(end>start)
            JSONObject().put("title",title(item)).put("start",start.toString()).put("end",end.toString())
                .put("allDay",start==date.atStartOfDay() && end==date.plusDays(1).atStartOfDay())
        })
        val taskFailed=incoming.optString("taskStatus")=="unavailable"
        if(incoming.has("tasks") || taskFailed) next.put("taskReply",JSONObject()
            .put("date",date.toString()).put("requestId",incoming.optString("requestId").take(64))
            .put("failed",taskFailed))
        val oldTasks=old.optJSONObject("googleTasks")?.takeIf { it.optString("date")==date.toString() }?.optJSONArray("items")
        val oldByTitle=(0 until (oldTasks?.length()?:0)).map {oldTasks!!.getJSONObject(it)}.groupBy {title(it)}
        val rows=incoming.optJSONArray("tasks")
        val counts=(0 until (rows?.length()?:0)).map{title(rows!!.getJSONObject(it))}.groupingBy{it}.eachCount()
        if(!taskFailed && incoming.has("tasks")) next.put("googleTasks",section("tasks"){ item ->
            val label=title(item)
            val task=JSONObject().put("id",id(item)).put("title",label).put("done",item.optBoolean("done",item.optBoolean("isCompleted")))
                .put("minutes",item.optInt("minutes",0).coerceIn(0,1440))
            if(item.has("subtasks")){
                val sub=item.getJSONArray("subtasks")
                require(sub.length()<=200)
                val children=JSONArray()
                for(j in 0 until sub.length()){
                    val child=sub.getJSONObject(j)
                    children.put(JSONObject().put("id",id(child)).put("title",title(child))
                        .put("done",child.optBoolean("done",child.optBoolean("completed",child.optBoolean("isCompleted")))))
                }
                task.put("subtasks",children)
            } else if(counts[label]==1) {
                val prior=oldByTitle[label]?.singleOrNull()?.optJSONArray("subtasks")
                if(prior!=null && prior.length()>0) task.put("subtasks",prior).put("previous",true)
            }
            task
        })
        if(!taskFailed && incoming.has("tasks")) next.getJSONObject("googleTasks").put("requestId",incoming.optString("requestId").take(64))
        return next
    }

    @Synchronized fun receive(dir:File, raw:String, now:LocalDateTime=LocalDateTime.now()):JSONObject {
        require(raw.length in 2..65536)
        val file=File(dir,"desk-day.json")
        val old=if(file.exists())JSONObject(file.readText()) else JSONObject()
        val input=scoped(JSONObject(raw))
        val next=mergeSnapshot(old,input,now)
        val temp=File(dir,"desk-day.incoming")
        temp.writeText(next.toString())
        check(temp.renameTo(file))
        val result=JSONObject().put("updated",now.format(fmt))
        for(key in listOf("events","tasks","goals")) if(input.has(key)) result.put(key,input.getJSONArray(key).length())
        if(input.optString("calendarStatus")=="unavailable"){
            result.remove("events")
            result.put("calendarStatus","previous data retained")
        }
        input.optJSONArray("tasks")?.let {tasks ->
            result.put("subtasks",(0 until tasks.length()).sumOf { tasks.getJSONObject(it).optJSONArray("subtasks")?.length()?:0 })
        }
        return result
    }
}
