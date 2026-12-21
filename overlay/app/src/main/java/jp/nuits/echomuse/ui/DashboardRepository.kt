package jp.nuits.echomuse.ui

import java.io.File
import java.time.LocalDateTime
import org.json.JSONObject
import java.time.temporal.ChronoUnit

internal data class Appointment(val start: LocalDateTime, val title: String, val end: LocalDateTime?=null, val allDay:Boolean=false)
internal data class DeskSubtask(val title:String,val done:Boolean,val id:String="")
internal data class DeskTask(val title: String, val minutes: Int, val done: Boolean = false,
    val subtasks:List<DeskSubtask> = emptyList(), val previous:Boolean=false,val id:String="") {
    val progress:String get() = if(subtasks.isEmpty()) "" else
        (if(previous) "前回 " else "") + "${subtasks.count{it.done}}/${subtasks.size}"
}
internal data class DashboardData(
    val events: List<Appointment>, val tasks: List<DeskTask>,
    val temperature: Int?, val weather: String, val goal: String, val step: String,
    val calendarAsOf:String="", val tasksAsOf:String="", val weatherAsOf:String="", val city:String="",
    val daylight:Boolean=true, val goals:List<String> = emptyList(),val goalStamp:String="",
    val goalRequest:String="",val goalFailed:Boolean=false,
    val calendarRequest:String="",val calendarFailed:Boolean=false,
    val taskRequest:String="",val taskFailed:Boolean=false
) {
    fun upcoming(now: LocalDateTime) = events.filter {
        it.start.toLocalDate() <= now.toLocalDate() && (it.end?.isAfter(now) ?: (it.start >= now.truncatedTo(ChronoUnit.MINUTES)))
    }.sortedWith(compareBy<Appointment> { it.allDay }.thenBy { it.start }).take(3)
}

internal interface DashboardRepository {
    fun snapshot(now: LocalDateTime): DashboardData
}

internal fun readDashboard(day:JSONObject, sky:JSONObject, now:LocalDateTime):DashboardData {
    val today=now.toLocalDate().toString()
    fun section(name:String)=day.optJSONObject(name)?.takeIf { it.optString("date")==today }
    val reply=section("calendarReply")
    val calendar=section("calendar")
    val google=section("googleTasks")
    val taskReply=section("taskReply")
    val list=calendar?.optJSONArray("items")
    val items=google?.optJSONArray("items")
    val events=(0 until (list?.length()?:0)).mapNotNull { i ->
        val e=list!!.optJSONObject(i) ?: return@mapNotNull null
        runCatching {
            Appointment(LocalDateTime.parse(e.getString("start")),e.getString("title"),
                LocalDateTime.parse(e.getString("end")),e.optBoolean("allDay"))
        }.getOrNull()
    }
    val tasks=(0 until (items?.length()?:0)).mapNotNull {i ->
        val item=items!!.optJSONObject(i)?:return@mapNotNull null
        val sub=item.optJSONArray("subtasks")
        val children=(0 until (sub?.length()?:0)).mapNotNull { j ->
            sub?.optJSONObject(j)?.let { DeskSubtask(it.optString("title"),it.optBoolean("done",it.optBoolean("completed")),it.optString("id")) }
        }
        DeskTask(item.optString("title"),item.optInt("minutes"),item.optBoolean("done"),children,item.optBoolean("previous"),item.optString("id"))
    }
    val tracking=day.optJSONObject("tracking") ?: JSONObject()
    val goals=tracking.optJSONArray("items")
    val stamp=sky.optString("time")
    val current=stamp.startsWith(today)
    return DashboardData(events,tasks,if(current) sky.optInt("temp") else null,
        if(current) sky.optString("weather") else "", "まだ目標はありません","Muse に固定を頼めます",
        calendar?.optString("time").orEmpty(),google?.optString("time").orEmpty(),
        if(current)stamp.takeLast(5) else "",sky.optString("city"),sky.optBoolean("daylight",true),
        (0 until (goals?.length()?:0)).map {goals!!.getString(it)},tracking.optString("stamp"),
        tracking.optString("requestId"),tracking.optBoolean("failed"),
        reply?.optString("requestId").orEmpty(),reply?.optBoolean("failed")==true,
        taskReply?.optString("requestId").orEmpty(),taskReply?.optBoolean("failed")==true)
}

internal class LocalDashboard(private val dir:File):DashboardRepository {
    override fun snapshot(now:LocalDateTime):DashboardData {
        fun load(name:String):JSONObject {
            val file=File(dir,name)
            return if(file.isFile) JSONObject(file.readText()) else JSONObject()
        }
        return readDashboard(load("desk-day.json"),load("desk-sky.json"),now)
    }
}
