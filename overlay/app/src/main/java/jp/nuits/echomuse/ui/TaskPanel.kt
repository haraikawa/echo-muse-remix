package jp.nuits.echomuse.ui

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*
import jp.nuits.echomuse.R
import jp.nuits.echomuse.service.EchoMuseRuntime as Muse
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlin.math.abs

internal class TaskPanel(private val host:MainActivity,private val desk:DeskPanel):FrameLayout(host) {
    private val sources get()=desk.sources
    private val local get()=sources.isLocal
    private val prefs=host.getSharedPreferences("task-focus",0)
    private val boot=Settings.Global.getInt(host.contentResolver,Settings.Global.BOOT_COUNT,-1)
    private var focus=FocusClock(prefs.getString("active","").orEmpty(),prefs.getLong("since",0),
        prefs.getLong("base",0)).restore(boot>=0 && prefs.getInt("boot",-2)==boot,now())
    private var day=LocalDate.now()
    private var selected=""
    private var status=if(!local && prefs.contains("pending")) "結果未確認・更新してください" else ""
    private var waiting=""
    private var request:TaskRequest?=null
    private var lastSave=0L
    private var deadline=0L
    private var night=false
    private var shown:List<DeskTask>?=null
    private var time:TextView?=null
    private var hint:TextView?=null
    private var clock:TextView?=null
    private var list:ScrollView?=null
    private val rows get()=desk.today
    private fun now()=SystemClock.elapsedRealtime()
    private fun DeskTask.key()=sources.active.source.name+":"+if(id.isEmpty()) "name:$day:$title" else "id:$id"
    private fun active()=rows.firstOrNull {it.key()==focus.key}
    private fun current()=rows.firstOrNull {it.key()==selected}
    private fun duration(ms:Long):String {
        val sec=ms.coerceAtLeast(0)/1000
        return "%02d:%02d:%02d".format(sec/3600,sec/60%60,sec%60)
    }
    private fun spent(key:String)=if(focus.key==key) focus.elapsed(now()) else prefs.getLong("spent:$key",0)
    private fun save(){
        val edit=prefs.edit().putInt("boot",boot).putString("active",focus.key)
            .putLong("since",focus.since).putLong("base",focus.base)
        if(focus.key.isNotEmpty()) edit.putLong("spent:"+focus.key,focus.elapsed(now()))
        edit.apply()
    }
    private fun stop(){
        save()
        focus=FocusClock()
        save()
        desk.timerLabel(null)
    }
    private fun confirm(msg:String,ok:String,action:()->Unit){
        AlertDialog.Builder(host).setMessage(msg).setNegativeButton("キャンセル",null)
            .setPositiveButton(ok){_,_->action()}.show()
    }
    private fun toggle(t:DeskTask){
        if(focus.key==t.key()){stop();render();return}
        fun start(){
            if(t !in rows || t.done || !t.uniqueIn(rows)) return
            stop()
            focus=FocusClock(t.key(),now(),spent(t.key()))
            save()
            render()
        }
        if(focus.key.isEmpty()) start() else confirm("今の計測を止めて「${t.title}」を開始しますか？","切り替え"){start()}
    }
    private fun note(msg:String){status=msg;render()}
    fun switchTo(source:TaskSource):Boolean {
        if(source==sources.active.source)return true
        if(waiting.isNotEmpty() || focus.key.isNotEmpty()){
            Toast.makeText(host,"更新完了を待ち、タイマーを一時停止してください",Toast.LENGTH_LONG).show()
            return false
        }
        close()
        sources.select(source)
        desk.reloadTasks()
        selected=""
        shown=null
        request=null
        status=if(!local && prefs.contains("pending")) "結果未確認・更新してください" else ""
        return true
    }
    private fun edit(t:DeskTask?){
        if(!local)return
        host.editLocalTask(t,{name,estimate,children->
            if(!local || (t!=null && t !in rows))return@editLocalTask note("対象を確認できません")
            val id=sources.local.edit(t,name,estimate,children)
            desk.reloadTasks()
            selected=rows.first {it.id==id}.key()
            note("端末に保存しました")
        },{
            if(t!=null && local && t in rows){
                if(focus.key==t.key())stop()
                sources.local.delete(t.id)
                prefs.edit().remove("spent:"+t.key()).apply()
                desk.reloadTasks()
                selected=""
                note("削除しました")
            }
        })
    }
    private fun send(r:TaskRequest){
        if(waiting.isNotEmpty()) return
        if(day!=LocalDate.now() || r.date!=day) return note("日付が変わりました・更新してください")
        val t=r.task
        if(t!=null && (t !in rows || !t.uniqueIn(rows))) return note("対象を確認できません・更新してください")
        if(local){
            sources.local.apply(r)
            if(t!=null && r.child==null && focus.key==t.key())stop()
            desk.reloadTasks()
            note("端末に保存しました")
            return
        }
        if(Muse.integrationId()==null)return note("設定 → 連携で初回登録してください")
        if(!r.refresh && prefs.contains("pending")) return note("前回の結果を更新で確認してください")
        val id=UUID.randomUUID().toString()
        val json=runCatching{sources.google.message(r,id)}.getOrNull() ?: return note("タスクIDが必要です・更新してください")
        waiting="google-$id"
        request=r
        deadline=now()+150000
        if(!r.refresh) prefs.edit().putString("pending",id).apply()
        if(!Muse.sendDashboardChat(json){
            post {if(waiting=="google-$id") note("応答待ち・再送しません")}
        }){
            if(!r.refresh) prefs.edit().remove("pending").apply()
            waiting=""
            return note("未送信・Museに接続してください")
        }
        if(t!=null && r.child==null && focus.key==t.key()) stop()
        note(if(r.refresh)"Muse に更新を依頼中…" else "Google Tasks の結果を確認中…")
    }
    fun received(){
        if(waiting.isNotEmpty()){
            if(desk.taskReply==waiting){
                waiting=""
                if(!desk.taskFailed)prefs.edit().remove("pending").apply()
                status=when {
                    desk.taskFailed -> "Google Tasks 接続を確認"
                    request?.refresh==true -> "更新しました"
                    request?.matches(rows)==true -> "反映を確認しました"
                    else -> "結果未確認・Google Tasksで確認"
                }
            }
        }
        tick()
        if(visibility==VISIBLE) render()
    }
    init { visibility=GONE;isClickable=true }
    fun open(t:DeskTask?){
        selected=(t ?: active() ?: current()?.takeUnless {it.done} ?: rows.firstOrNull {!it.done} ?: rows.firstOrNull())?.key().orEmpty()
        visibility=VISIBLE
        render()
    }
    fun close(){
        visibility=GONE
        list=null
    }
    fun tick(){
        if(day!=LocalDate.now()){day=LocalDate.now();shown=null}
        if(focus.key.isNotEmpty()){
            if(active()?.done==true) stop() else {
                if(now()-lastSave>=15000L){save();lastSave=now()}
                desk.timerLabel((active()?.title ?: "計測中").take(8)+"  "+duration(focus.elapsed(now())))
            }
        }
        if(waiting.isNotEmpty() && now()>deadline){waiting="";status="結果未確認・更新してください";shown=null}
        if(visibility!=VISIBLE) return
        if(shown!=rows || night!=Muse.state.value.nightDimEnabled) render()
        updateTime()
    }
    private fun updateTime(){
        clock?.text=LocalTime.now().toString().take(5)
        val t=current() ?: return
        val ms=spent(t.key())
        time?.text=duration(ms)
        val left=t.minutes*60000L-ms
        hint?.text=(if(focus.key==t.key()) "計測中" else if(ms>0)"記録済み" else "Echo 内")+
            if(t.minutes==0)"\n見積なし" else "\n"+(if(left>=0)"残り " else "超過 ")+duration(abs(left)).let {if(it.startsWith("00:"))it.drop(3) else it}
    }
    private fun render(){
        if(visibility!=VISIBLE) return
        val offset=if(shown==rows) list?.scrollY else null
        removeAllViews()
        night=Muse.state.value.nightDimEnabled
        shown=rows
        val bg=if(night)"#202120" else "#fffefa"
        val ink=if(night)"#edece6" else "#252924"
        val muted=if(night)"#b2b9b4" else "#646c67"
        val pale=if(night)"#292b29" else "#f5f4ef"
        val tint=if(night)"#304639" else "#e1ebe1"
        val accent=if(night)"#abd3bb" else "#38664e"
        setBackgroundColor(Color.parseColor(bg))
        fun box(x:Int,y:Int,w:Int,h:Int,text:String,size:Int=20,color:String=ink,fill:String=bg,
                left:Boolean=false,action:(()->Unit)?=null):TextView {
            val v=TextView(host).apply {
                typeface=resources.getFont(R.font.biz_udp)
                setTextSize(TypedValue.COMPLEX_UNIT_PX,size.toFloat())
                setTextColor(Color.parseColor(color))
                gravity=if(left) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
                maxLines=if(text.contains("\n"))2 else 1
                ellipsize=TextUtils.TruncateAt.END
                background=GradientDrawable().apply {setColor(Color.parseColor(fill));cornerRadius=12f}
                if(action!=null)setOnClickListener {action()}
            }
            v.text=text
            addView(v,LayoutParams(w,h).apply {leftMargin=x;topMargin=y})
            return v
        }
        fun column(x:Int,y:Int,w:Int,h:Int,fill:String,scroll:Int,build:LinearLayout.()->Unit):ScrollView {
            val scrollView=ScrollView(host)
            scrollView.setBackgroundColor(Color.parseColor(fill))
            scrollView.addView(LinearLayout(host).apply {orientation=LinearLayout.VERTICAL;build()})
            addView(scrollView,LayoutParams(w,h).apply {leftMargin=x;topMargin=y})
            scrollView.post {scrollView.scrollTo(0,scroll)}
            return scrollView
        }
        fun LinearLayout.row(label:String,detail:String,color:String,fill:String,h:Int,click:()->Unit){
            val cell=LinearLayout(host).apply {
                orientation=LinearLayout.VERTICAL
                gravity=Gravity.CENTER_VERTICAL
                setPadding(14,0,10,0)
                background=GradientDrawable().apply {setColor(Color.parseColor(fill));cornerRadius=12f}
                setOnClickListener {click()}
                for(line in listOf(label,detail).filter {it.isNotEmpty()}){
                    addView(TextView(host).apply {
                        text=line
                        typeface=resources.getFont(R.font.biz_udp)
                        setTextSize(TypedValue.COMPLEX_UNIT_PX,if(line==label)19f else 15f)
                        setTextColor(Color.parseColor(if(line==label)color else muted))
                        maxLines=1
                        ellipsize=TextUtils.TruncateAt.END
                    },LinearLayout.LayoutParams(-1,-2))
                }
            }
            addView(cell,LinearLayout.LayoutParams(-1,h).apply {setMargins(8,2,8,2)})
        }
        val t=current() ?: rows.firstOrNull()
        selected=t?.key().orEmpty()
        box(0,2,74,64,"‹",34){close()}
        box(78,2,152,64,"今日のタスク",22,left=true)
        box(230,2,118,64,"${rows.count{it.done}} / ${rows.size} 完了",16,accent)
        box(352,2,260,64,status.ifEmpty {if(local)"この端末に保存" else "Google Tasks  "+desk.stamp},16,muted)
        if(!local)box(614,2,80,64,if(waiting.isEmpty())"更新" else "…",18,accent,pale){send(TaskRequest())}
        clock=box(696,2,96,64,"",24)
        if(local)box(794,2,162,64,"＋ 追加",19,accent){edit(null)}
        box(0,68,960,1,"",fill=tint)
        list=column(0,70,333,410,pale,offset ?: (rows.indexOf(t)-2).coerceAtLeast(0)*78){
            rows.forEach {item->
                val running=item.key()==focus.key
                val sub=listOfNotNull(if(item.done)"完了" else if(item.minutes>0)"${item.minutes} 分" else "見積なし",
                    if(item.progress.isEmpty())null else "子 "+item.progress,if(running)"計測中" else null).joinToString(" ・ ")
                row((if(item.done)"✓   " else if(running)"▶   " else "○   ")+item.title,sub,
                    if(item.done) muted else ink,if(item==t)tint else pale,74){selected=item.key();render()}
            }
        }
        if(focus.key.isNotEmpty() && active()==null)
            box(10,404,310,66,"計測を停止 "+duration(focus.elapsed(now())),18,accent,tint){stop();render()}
        if(t==null){
            box(346,160,600,120,if(local)"「＋ 追加」で端末にタスクを作成" else if(desk.stamp.isEmpty())"「更新」で今日のタスクを取得" else "今日のタスクはありません",22,muted)
            return
        }
        box(357,70,410,60,t.title,24,left=true){AlertDialog.Builder(host).setMessage(t.title).setPositiveButton("閉じる",null).show()}
        box(767,70,182,60,if(t.progress.isEmpty())"" else "サブタスク  "+t.progress,16,muted)
        box(357,130,579,90,"",fill=pale)
        time=box(362,131,256,88,"",49,ink,pale)
        hint=box(618,131,137,88," \n ",16,accent,pale)
        box(764,145,154,60,when {t.done->"完了済み";focus.key==t.key()->"一時停止";spent(t.key())>0->"再開";else->"開始"},
            20,"#ffffff",if(t.done)"#646c67" else "#38664e"){if(!t.done)toggle(t)}
        if(t.subtasks.isEmpty()) box(357,241,570,90,"サブタスクなし",18,muted)
        else column(349,222,595,180,bg,0){
            t.subtasks.forEach {sub->
                row((if(sub.done)"☑   " else "□   ")+sub.title,"",if(sub.done)muted else ink,bg,56){
                    if(t.previous || t.subtasks.count {if(sub.id.isEmpty())it.title==sub.title else it.id==sub.id}!=1)
                        note("対象が不明・更新してください")
                    else send(TaskRequest(t,sub))
                }
            }
        }
        if(local)box(357,410,283,60,"編集",20,ink,pale){edit(t)}
        box(655,410,281,60,if(waiting.isNotEmpty())"確認中…" else if(t.done)"完了を取り消す" else "このタスクを完了",20,accent,tint){
            val n=t.subtasks.count {!it.done}
            if(waiting.isNotEmpty()) return@box
            if(!t.done && (n>0 || t.previous)) confirm("未完了の子が${n}件あります。親だけ完了しますか？","親を完了"){send(TaskRequest(t))}
            else send(TaskRequest(t))
        }
        updateTime()
    }
}
