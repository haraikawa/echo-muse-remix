package jp.nuits.echomuse.ui

import org.json.JSONObject
import java.time.LocalDate

internal data class FocusClock(val key:String="",val since:Long=0,val base:Long=0) {
    fun elapsed(now:Long)=base+if(key.isEmpty()) 0 else (now-since).coerceAtLeast(0)
    fun restore(sameBoot:Boolean,now:Long)=if(sameBoot && since<=now) this else FocusClock()
}

internal fun DeskTask.uniqueIn(rows:List<DeskTask>)=rows.singleOrNull {
    if(id.isEmpty()) it.title==title else it.id==id
}?.title==title

internal data class TaskRequest(val task:DeskTask?=null,val child:DeskSubtask?=null,
    val date:LocalDate=LocalDate.now()) {
    val refresh=task==null
    val desired=!(child?.done ?: task?.done ?: false)
    fun message(requestId:String):JSONObject {
        if(refresh)return DashboardWire.request(DashboardIntent.TASKS,requestId)
        val parent=requireNotNull(task)
        val params=JSONObject().put("id",child?.id ?: parent.id).put("done",desired)
        if(child!=null)params.put("parentId",parent.id)
        return DashboardWire.request(DashboardIntent.TOGGLE,requestId,params)
    }
    fun matches(rows:List<DeskTask>):Boolean {
        if(refresh) return true
        val target=task ?: return false
        if(target.id.isEmpty())return false
        val row=rows.singleOrNull {it.id==target.id} ?: return false
        if(row.title!=target.title)return false
        if(child==null) return row.done==desired
        val sub=row.subtasks.singleOrNull {if(child.id.isEmpty()) it.title==child.title else it.id==child.id}
        return !row.previous && sub?.title==child.title && sub.done==desired
    }
}
