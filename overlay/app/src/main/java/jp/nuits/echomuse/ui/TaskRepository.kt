package jp.nuits.echomuse.ui

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

internal enum class TaskSource(val label:String) {
    GOOGLE("Google Tasks"), LOCAL("端末内")
}

internal interface TaskRepository {
    val source:TaskSource
    fun snapshot(dashboard:DashboardData, day:LocalDate):DashboardData
}

internal class GoogleTasksRepository:TaskRepository {
    override val source=TaskSource.GOOGLE
    override fun snapshot(dashboard:DashboardData,day:LocalDate)=dashboard
    fun message(request:TaskRequest,id:String)=request.message("google-$id")
}

// This store is separate from all Muse snapshots. Only the local editor can write it.
internal class LocalTaskRepository(
    private val load:()->String,
    private val save:(String)->Unit
):TaskRepository {
    override val source=TaskSource.LOCAL
    private fun read():JSONArray=JSONArray(load())
    override fun snapshot(dashboard:DashboardData,day:LocalDate):DashboardData {
        val rows=read()
        val items=(0 until rows.length()).mapNotNull {i->
            val item=rows.getJSONObject(i)
            if(item.optBoolean("done") && item.optString("completedOn")!=day.toString())return@mapNotNull null
            val children=item.getJSONArray("children")
            DeskTask(item.getString("title"),item.getInt("minutes"),item.getBoolean("done"),
                (0 until children.length()).map {j->
                    val sub=children.getJSONObject(j)
                    DeskSubtask(sub.getString("title"),sub.getBoolean("done"),sub.getString("id"))
                },id=item.getString("id"))
        }
        return dashboard.copy(tasks=items,tasksAsOf="保存済み",taskRequest="",taskFailed=false)
    }
    private fun find(rows:JSONArray,id:String):JSONObject =
        (0 until rows.length()).map {rows.getJSONObject(it)}.single {it.getString("id")==id}
    private fun label(value:String)=value.trim().also {require(it.length in 1..160)}
    fun edit(old:DeskTask?,title:String,minutes:Int,children:List<Pair<String,String>>):String {
        require(minutes in 0..1440)
        val rows=read()
        val item=if(old==null)JSONObject().put("id",UUID.randomUUID().toString())
            .put("done",false).put("children",JSONArray()).also {rows.put(it)}
            else find(rows,old.id)
        val previous=item.getJSONArray("children")
        val updated=JSONArray()
        val ids=mutableSetOf<String>()
        for((id,text) in children){
            val sub=if(id.isEmpty())JSONObject().put("id",UUID.randomUUID().toString()).put("done",false)
                else find(previous,id)
            require(ids.add(sub.getString("id")))
            updated.put(sub.put("title",label(text)))
        }
        item.put("title",label(title)).put("minutes",minutes).put("children",updated)
        save(rows.toString())
        return item.getString("id")
    }
    fun apply(request:TaskRequest){
        if(request.refresh)return
        val rows=read()
        val item=find(rows,requireNotNull(request.task).id)
        val target=request.child?.let {find(item.getJSONArray("children"),it.id)} ?: item
        target.put("done",request.desired)
        if(request.child==null)target.put("completedOn",if(request.desired)request.date.toString() else "")
        save(rows.toString())
    }
    fun delete(id:String){
        val rows=read()
        val index=(0 until rows.length()).single {rows.getJSONObject(it).getString("id")==id}
        rows.remove(index)
        save(rows.toString())
    }
}

internal class TaskSources(private val prefs:SharedPreferences){
    val google=GoogleTasksRepository()
    val local=LocalTaskRepository({prefs.getString("local.rows",null) ?: "[]"},
        {prefs.edit().putString("local.rows",it).apply()})
    val isLocal get()=prefs.getBoolean("localMode",false)
    val active:TaskRepository get()=if(isLocal)local else google
    fun select(source:TaskSource){prefs.edit().putBoolean("localMode",source==TaskSource.LOCAL).apply()}
}
