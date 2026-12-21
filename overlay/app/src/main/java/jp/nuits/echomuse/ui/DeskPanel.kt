package jp.nuits.echomuse.ui

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import jp.nuits.echomuse.R
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.EditText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.drawable.Drawable

/** Logical pixels on the 960 x 480 panel. No network or account access. */
internal class DeskPanel(
    private val host: MainActivity,
    private val settings: () -> Unit,
    nightControl: NightControl,
    private val scope:CoroutineScope,
    private val sky:WeatherSync,
    private val repo: DashboardRepository = LocalDashboard(host.filesDir)
) : FrameLayout(host) {
    private val prefs = host.getSharedPreferences("desk", 0)
    private val font = resources.getFont(R.font.biz_udp)
    private val painters = mutableListOf<(Boolean) -> Unit>()
    private var night: Boolean? = null
    private val left = Gravity.START or Gravity.CENTER_VERTICAL
    private val right = Gravity.END or Gravity.CENTER_VERTICAL
    private fun tone(day: String, dark: String) = Color.parseColor(if (night == true) dark else day)
    private val textColor get() = tone("#292a26", "#f5f3ee")
    private val muted get() = tone("#706f69", "#b4b4ac")
    private val sage get() = tone("#477561", "#93c4ab")
    private val line get() = tone("#e6e4de", "#41423f")
    private fun View.at(x: Int,y: Int,w: Int,h: Int) {
        this@DeskPanel.addView(this, LayoutParams(w,h).apply { leftMargin=x; topMargin=y })
    }
    private fun block(x:Int,y:Int,w:Int,h:Int,r:Int=0,color:()->Int) {
        val v=View(host)
        v.at(x,y,w,h)
        painters += { v.background=GradientDrawable().apply { setColor(color()); cornerRadius=r.toFloat() } }
    }
    private fun txt(s:String,x:Int,y:Int,w:Int,h:Int,size:Int,
                    align:Int=left,color:()->Int={textColor}):TextView {
        val v=TextView(host).apply {
            text=s
            gravity=align
            typeface=font
            setTextSize(TypedValue.COMPLEX_UNIT_PX,size.toFloat())
            includeFontPadding=false
            maxLines=1
            ellipsize=TextUtils.TruncateAt.END
        }
        v.at(x,y,w,h)
        painters += { v.setTextColor(color()) }
        return v
    }
    private fun glyph(v:TextView,id:Int,size:Int=21) {
        val d=host.getDrawable(id)!!.mutate()
        d.setTint(v.currentTextColor)
        d.setBounds(0,0,size,size)
        v.compoundDrawablePadding=11
        v.setCompoundDrawables(d,null,null,null)
    }
    private val appList=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    private var editor:android.app.Dialog?=null
    private val defaults=listOf("music","memo","files")
    private data class Entry(val key:String,val title:String,val intent:Intent?,val icon:Int=0,val image:Drawable?=null)
    lateinit var openMusic:()->Unit
    private fun apps():List<Entry> {
        val pm=host.packageManager
        val base=listOf(
            Entry("music","音楽プレイヤー",null,R.drawable.desk_music),
            Entry("memo","メモ",null,R.drawable.desk_memo),
            Entry("files","ファイル",Intent.makeMainActivity(ComponentName("com.android.documentsui",
                "com.android.documentsui.LauncherActivity")),R.drawable.desk_folder)
        )
        val other=pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
            .filterNot {it.activityInfo.packageName in setOf(host.packageName,"com.android.documentsui")}
            .map {
                val c=ComponentName(it.activityInfo.packageName,it.activityInfo.name)
                Entry(c.flattenToString(),if(c.packageName=="com.android.settings") "本体設定"
                    else it.loadLabel(pm).toString(),Intent.makeMainActivity(c),image=it.loadIcon(pm))
            }.sortedBy {it.title}
        return base+other
    }
    private fun keys():List<String> {
        val saved=prefs.getString("appOrder",null)
        if(saved!=null) return saved.split('|').filter {it.isNotEmpty()}.distinct()
        return listOf("retone","slot3","slot4").mapIndexed { i,k ->
            val old=prefs.getString(k,null)
            when(old?.substringBefore('/')){
                null -> defaults[i]
                "audio.musicos.home" -> "music"
                "com.android.documentsui" -> "files"
                else -> old
            }
        }.distinct()
    }
    private fun saveOrder(order:List<String>){
        prefs.edit().putString("appOrder",order.joinToString("|")).apply()
        refreshApps()
    }
    fun closeEditor() { editor?.dismiss() }
    private fun showEditor(builder:AlertDialog.Builder){
        closeEditor()
        editor=builder.show()
    }
    fun editApps(){
        val order=keys()
        val available=apps().associateBy {it.key}
        val rows=LinearLayout(host).apply {orientation=LinearLayout.VERTICAL}
        order.forEachIndexed { i,key ->
            val row=LinearLayout(host).apply {gravity=Gravity.CENTER_VERTICAL}
            row.addView(TextView(host).apply {
                text=available[key]?.title?:"未インストール"
                typeface=font; textSize=17f;gravity=left;maxLines=1;ellipsize=TextUtils.TruncateAt.END
            },LinearLayout.LayoutParams(0,62,1f))
            fun move(by:Int){
                val next=order.toMutableList()
                java.util.Collections.swap(next,i,i+by)
                saveOrder(next)
                editApps()
            }
            row.addView(txtButton("↑",68){move(-1)}.apply {
                contentDescription="上へ";isEnabled=i>0;alpha=if(isEnabled)1f else .2f
            })
            row.addView(txtButton("↓",68){move(1)}.apply {
                contentDescription="下へ";isEnabled=i<order.lastIndex;alpha=if(isEnabled)1f else .2f
            })
            row.addView(txtButton("外す",90){saveOrder(order-key); editApps()})
            rows.addView(row)
        }
        val scroll=ScrollView(host).apply {setPadding(32,0,18,0);addView(rows)}
        showEditor(AlertDialog.Builder(host).setTitle("左のアプリを編集")
            .setView(scroll).setNeutralButton("＋ アプリを追加"){_,_->choose(null)}
            .setPositiveButton("完了",null))
    }
    private fun txtButton(value:String,w:Int,job:()->Unit)=android.widget.Button(host).apply {
        text=value;typeface=font;textSize=16f
        setPadding(0,0,0,0)
        layoutParams=LinearLayout.LayoutParams(w,62)
        setOnClickListener {job()}
    }
    fun chooseCity(){
        val input=EditText(host).apply {
            hint="郵便番号 7 桁 または 市区町村名"
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface=font
            setSingleLine(true)
        }
        showEditor(AlertDialog.Builder(host).setTitle("天気の表示地域")
            .setMessage("郵便番号は HeartRails Geo API、地名は Open-Meteo で検索します。")
            .setView(input).setNegativeButton("キャンセル",null)
            .setPositiveButton("検索"){_,_->
                val query=input.text.toString().trim().take(60)
                if(query.length<2) return@setPositiveButton
                scope.launch {
                    val cities=withContext(Dispatchers.IO){runCatching {sky.search(query)}.getOrNull()}
                    if(!host.hasWindowFocus() && !isShown) return@launch
                    if(cities.isNullOrEmpty()){
                        Toast.makeText(host,if(cities==null)"通信できません" else "地名が見つかりません",Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    showEditor(AlertDialog.Builder(host).setTitle("天気の表示地域")
                        .setItems(cities.map{if(it.has("postal")) it.optString("region") else it.optString("region")+"　"+it.optString("city")}.toTypedArray()){_,n->
                            scope.launch {
                                val ok=withContext(Dispatchers.IO){runCatching{sky.refresh(cities[n])}.getOrDefault(false)}
                                if(ok)update(LocalDateTime.now(),true)
                                else Toast.makeText(host,"天気を取得できません",Toast.LENGTH_LONG).show()
                            }
                        }.setNegativeButton("戻る"){_,_->chooseCity()})
                }
            })
    }
    private fun choose(replace:String?){
        val order=keys()
        val choices=apps().filter {it.key !in order}
        val builder=AlertDialog.Builder(host).setTitle(if(replace==null)"アプリを追加" else "アプリを変更")
        if(choices.isEmpty()) builder.setMessage("追加できるアプリはありません。端末にアプリを入れると、ここに表示されます。")
        else builder.setItems(choices.map {it.title}.toTypedArray()){_,index ->
            val key=choices[index].key
            saveOrder(if(replace==null) order+key else order.map {if(it==replace) key else it})
            if(replace==null) editApps()
        }
        showEditor(builder.setNegativeButton("戻る"){_,_->if(replace==null) editApps()})
    }
    fun refreshApps(){
        val available=apps().associateBy {it.key}
        appList.removeAllViews()
        val order=keys()
        for(key in order){
            val entry=available[key]?:continue
            appList.addView(ImageButton(host).apply {
                contentDescription=entry.title
                setBackgroundColor(Color.TRANSPARENT)
                scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
                setPadding(21,15,21,15)
                if(entry.icon!=0){setImageResource(entry.icon);setColorFilter(textColor)}
                else setImageDrawable(entry.image)
                setOnClickListener {
                    if(key=="music"){openMusic();return@setOnClickListener}
                    if(key=="memo"){closeEditor();editor=host.openMemo(night==true);return@setOnClickListener}
                    val target=entry.intent
                    if(target==null || runCatching {host.startActivity(target)}.isFailure)
                        Toast.makeText(host,entry.title+" を開けません。設定から変更できます",Toast.LENGTH_SHORT).show()
                }
                setOnLongClickListener {choose(key);true}
            },72,if(order.size<=4)80 else 64)
        }
    }
    private val fmt=DateTimeFormatter.ofPattern("HH:mm")
    val clock:TextView
    val date:TextView
    val action:TextView
    val name:TextView
    private val heading:TextView
    private var goalScroll:kotlinx.coroutines.Job?=null
    private val detail:TextView
    private val weather:TextView
    private val city:TextView
    private val source:TextView
    private val count:TextView
    private val eta:TextView
    private val times=mutableListOf<TextView>()
    private val events=mutableListOf<TextView>()
    private val tasks=mutableListOf<TextView>()
    private val mins=mutableListOf<TextView>()
    private var pinned=""
    private lateinit var calendarButton:TextView
    private var calendarPending=""
    private var calendarNotice=""
    private var goalPending=""
    private var goalNotice=""
    val sources=TaskSources(host.getSharedPreferences("task-sources",0))
    private fun snapshot(now:LocalDateTime)=sources.active.snapshot(repo.snapshot(now),now.toLocalDate())
    fun reloadTasks()=update(LocalDateTime.now(),true)
    val taskReply get()=data.taskRequest
    val taskFailed get()=data.taskFailed
    private var data=snapshot(LocalDateTime.now())
    private var lastMinute:LocalDateTime?=null
    init {
        block(0,0,80,480){tone("#f4f3ef","#292a29")}
        block(621,0,1,480){line}
        block(12,402,56,1){line}
        ScrollView(host).apply {addView(appList);isVerticalScrollBarEnabled=true}.at(4,6,72,320)
        val gear=ImageButton(host).apply {
            setImageResource(R.drawable.ic_gear)
            contentDescription="設定"
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(21,17,21,17)
            scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
            setOnClickListener {settings()}
            setOnLongClickListener {host.startActivity(Intent(Settings.ACTION_SETTINGS));true}
        }
        gear.at(4,333,72,64)
        val mode=ImageButton(host).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(21,17,21,17)
            scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
            setOnClickListener {nightControl.toggle()}
            setOnLongClickListener {nightControl.edit();true}
        }
        mode.at(4,409,72,64)
        painters += { dark ->
            gear.setColorFilter(textColor)
            mode.setImageResource(if(dark) R.drawable.ic_sun else R.drawable.ic_moon)
            mode.contentDescription=if(dark) "昼モード・長押しで時間設定" else "夜モード・長押しで時間設定"
            mode.setColorFilter(muted)
        }
        val cal=txt("今日の予定",108,16,184,46,24)
        source=txt("Google Calendar",292,10,222,58,16,right){muted}
        cal.setOnClickListener {source.performClick()}
        calendarButton=txt("更新",520,9,78,60,17,Gravity.CENTER){sage}
        calendarButton.setOnClickListener {refreshCalendar()}
        block(108,73,486,65,12){tone("#eaf2eb","#293c32")}
        eta=txt("",477,73,105,65,16,right){sage}
        repeat(3){i ->
            val y=if(i==0)73 else 146+(i-1)*41
            val h=if(i==0)65 else 41
            times+=txt("",122,y,90,h,if(i==0)27 else 20)
            events+=txt("",217,y,if(i==0)255 else 376,h,if(i==0)26 else 20)
        }
        block(108,241,486,1){line}
        val todo=txt("タスク",108,252,180,47,24)
        todo.setOnClickListener {taskSheet()}
        count=txt("",317,252,277,47,17,right){muted}
        painters += {glyph(cal,R.drawable.desk_calendar,24);glyph(todo,R.drawable.desk_check,24)}
        repeat(3){i->
            tasks+=txt("",109,299+59*i,404,59,22)
            mins+=txt("",514,299+59*i,80,59,17,right){muted}
        }
        date=txt("",649,15,199,42,18)
        city=txt("",823,15,110,42,15,right){muted}
        clock=txt("",646,49,196,86,61).apply {
            letterSpacing=-0.04f
            fontFeatureSettings="tnum"
        }
        weather=txt("",844,57,90,70,24,right)
        painters += {glyph(weather,R.drawable.ic_sun,30);weather.compoundDrawablePadding=5;weather.compoundDrawables[0]?.setTint(0xffd79b35.toInt())}
        block(647,145,289,112,14){tone("#f8efe3","#39332d")}
        val title=txt("Muse と決めた目標",664,154,195,26,15){tone("#855932","#e6be9b")}
        painters += {glyph(title,R.drawable.desk_flag,18)}
        heading=txt("",664,183,258,34,20).apply {
            setSingleLine(true)
            ellipsize=null
        }
        detail=txt("",664,218,258,28,16){muted}
        txt("更新",868,143,68,41,16,Gravity.CENTER){sage}.setOnClickListener {refreshGoals()}
        name=txt("",630,396,322,32,19,Gravity.CENTER)
        action=txt("",630,420,322,59,16,Gravity.CENTER){muted}
        name.setOnClickListener {action.performClick()}
        applyTheme(false)
    }
    fun setNote(value:String) {
        if(value!=pinned){pinned=value;renderGoal()}
    }
    val today get()=data.tasks
    val stamp get()=data.tasksAsOf
    lateinit var openTask:(DeskTask?)->Unit
    private fun taskSheet(task:DeskTask?=null)=openTask(task)
    fun timerLabel(label:String?){
        count.text=label ?: if(sources.isLocal) "端末内　${data.tasks.count{it.done}} / ${data.tasks.size} 完了" else if(data.tasksAsOf.isEmpty()) "Google Tasks　未同期" else
            "Google Tasks  ${data.tasksAsOf}　${data.tasks.count{it.done}} / ${data.tasks.size} 完了"
    }
    private fun renderCalendar(){
        if(calendarPending.isNotEmpty() && calendarPending==data.calendarRequest){
            calendarPending=""
            calendarNotice=""
        }
        val pending=calendarPending.isNotEmpty()
        calendarButton.isEnabled=!pending
        calendarButton.text=if(pending)"更新中" else "更新"
        val label=when{
            pending -> "Muse に確認中…"
            calendarNotice.isNotEmpty() -> calendarNotice
            data.calendarFailed -> "取得できません"
            else -> "Google Calendar"
        }
        source.text=label+"  "+data.calendarAsOf.ifEmpty {"未同期"}
    }
    private fun refreshCalendar(){
        if(jp.nuits.echomuse.service.EchoMuseRuntime.integrationId()==null){Toast.makeText(host,"設定 → 連携で初回登録してください",Toast.LENGTH_LONG).show();return}
        if(calendarPending.isNotEmpty())return
        val id=java.util.UUID.randomUUID().toString()
        val date=java.time.LocalDate.now()
        val request="calendar-$id"
        calendarPending=request
        calendarNotice=""
        renderCalendar()
        val message=DashboardWire.request(DashboardIntent.CALENDAR,request)
        val sent=jp.nuits.echomuse.service.EchoMuseRuntime.sendDashboardChat(message){
            post {if(calendarPending==request){calendarPending="";calendarNotice="応答未確認";renderCalendar()}}
        }
        if(!sent){calendarPending="";calendarNotice="Muse 未接続";renderCalendar();return}
        scope.launch {
            kotlinx.coroutines.delay(120000L)
            if(calendarPending==request){calendarPending="";calendarNotice="応答未確認";renderCalendar()}
        }
    }
    private fun refreshGoals(){
        if(jp.nuits.echomuse.service.EchoMuseRuntime.integrationId()==null){Toast.makeText(host,"設定 → 連携で初回登録してください",Toast.LENGTH_LONG).show();return}
        if(goalPending.isNotEmpty())return
        val id=java.util.UUID.randomUUID().toString()
        goalPending=id
        goalNotice=""
        renderGoal()
        val msg=DashboardWire.request(DashboardIntent.GOALS,id)
        val sent=jp.nuits.echomuse.service.EchoMuseRuntime.sendDashboardChat(msg){
            post {if(goalPending==id){goalNotice="応答を確認中…";renderGoal()}}
        }
        if(!sent){goalPending="";goalNotice="Muse 未接続";renderGoal();return}
        scope.launch {
            kotlinx.coroutines.delay(120000L)
            if(goalPending==id){goalPending="";goalNotice="未確認・再度更新";renderGoal()}
        }
    }
    private fun scrollGoal(){
        goalScroll?.cancel()
        heading.scrollTo(0,0)
        if(!heading.isShown)return
        goalScroll=scope.launch {
            kotlinx.coroutines.delay(1800)
            val layout=heading.layout ?: return@launch
            val end=kotlin.math.ceil(layout.getLineWidth(0)).toInt()-heading.width
            if(end<=0)return@launch
            while(heading.isShown){
                val start=android.os.SystemClock.elapsedRealtime()
                while(heading.scrollX<end){
                    val elapsed=android.os.SystemClock.elapsedRealtime()-start
                    heading.scrollTo(minOf(end,(elapsed*32/1000).toInt()),0)
                    kotlinx.coroutines.delay(30)
                }
                kotlinx.coroutines.delay(2000)
                heading.scrollTo(0,0)
                kotlinx.coroutines.delay(1800)
            }
        }
    }
    override fun onVisibilityAggregated(isVisible:Boolean){
        super.onVisibilityAggregated(isVisible)
        if(isVisible)scrollGoal() else goalScroll?.cancel()
    }
    private fun renderGoal(){
        if(data.goalRequest.isNotEmpty() && data.goalRequest==goalPending){goalPending="";goalNotice=""}
        val synced=data.goalStamp.isNotEmpty()
        val items=data.goals
        val stamp=if(data.goalStamp.startsWith(java.time.LocalDate.now().toString()))data.goalStamp.takeLast(5)
            else data.goalStamp.drop(5)
        val goal=items.firstOrNull() ?: pinned.ifEmpty {if(synced)"進行中の目標なし" else "トラッキング未同期"}
        if(heading.text.toString()!=goal){heading.text=goal;scrollGoal()}
        detail.text=when {
            goalNotice.isNotEmpty()->goalNotice
            goalPending.isNotEmpty()->"Muse に確認中…"
            data.goalFailed->"取得できませんでした"
            synced->"${items.size} 件　$stamp　一覧 ›"
            pinned.isNotEmpty()->"固定メモ"
            else->"「更新」で取得できます"
        }
        val show=View.OnClickListener {
            val lines=items.mapIndexed {i,t->"${i+1}.  $t"}.toMutableList()
            if(pinned.isNotEmpty())lines.add("固定メモ　$pinned")
            if(lines.isEmpty())lines.add(heading.text.toString())
            showEditor(AlertDialog.Builder(host).setTitle("Muse のトラッキング　$stamp")
                .setMessage(lines.joinToString("\n\n")).setPositiveButton("閉じる",null)
                .setNeutralButton("更新"){_,_->refreshGoals()})
        }
        heading.setOnClickListener(show)
        detail.setOnClickListener(show)
    }
    fun applyTheme(dark:Boolean) {
        if(night==dark) return
        night=dark
        setBackgroundColor(tone("#fffefa","#202120"))
        painters.forEach {it(dark)}
        refreshApps()
        update(LocalDateTime.now(),true)
    }
    fun update(now:LocalDateTime,force:Boolean=false){
        val minute=now.truncatedTo(ChronoUnit.MINUTES)
        if(!force && minute==lastMinute) return
        if(force || minute!=lastMinute){
            data=runCatching {snapshot(now)}.getOrElse {data.copy(tasks=emptyList(),tasksAsOf="")}
        }
        lastMinute=minute
        city.text=data.city.ifEmpty {"地域設定"}
        city.setOnClickListener {chooseCity()}
        weather.text=data.temperature?.let {"$it°"}?:"—"
        val condition=data.weather
        val icon=when(condition){
            "晴れ" -> if(data.daylight) R.drawable.ic_sun else R.drawable.ic_moon
            "雨","雷雨" -> R.drawable.desk_rain
            "雪" -> R.drawable.desk_snow
            else -> R.drawable.desk_cloud
        }
        glyph(weather,icon,29)
        if(data.temperature==null) weather.setCompoundDrawables(null,null,null,null)
        weather.compoundDrawablePadding=4
        if(condition=="晴れ") weather.compoundDrawables[0]?.setTint(0xffd79b35.toInt())
        weather.contentDescription="$condition ${weather.text}"
        weather.setOnClickListener {
            if(data.city.isEmpty()) { chooseCity();return@setOnClickListener }
            showEditor(AlertDialog.Builder(host).setTitle("天気  "+data.city)
                .setMessage(if(data.temperature==null)"現在の天気は未取得です" else
                    "$condition　${data.temperature}℃　${data.weatherAsOf} 更新\nOpen-Meteo.com ・ HeartRails Geo API")
                .setNeutralButton("地域変更"){_,_->chooseCity()}.setPositiveButton("閉じる",null))
        }
        renderGoal()
        val list=data.upcoming(now)
        renderCalendar()
        fun time(e:Appointment)=if(e.allDay)"終日" else e.start.format(fmt)
        fun detailList(title:String, rows:List<String>){
            showEditor(AlertDialog.Builder(host).setTitle(title)
                .setItems(rows.toTypedArray(),null).setPositiveButton("閉じる",null))
        }
        source.setOnClickListener {
            detailList("今日の予定　"+data.calendarAsOf,data.events.sortedBy{it.start}.map {time(it)+"　"+it.title}
                .ifEmpty {listOf(if(data.calendarAsOf.isEmpty())"未同期" else "予定なし")})
        }
        times.indices.forEach {i ->
            val e=list.getOrNull(i)
            times[i].text=e?.let {time(it)}?:""
            events[i].text=e?.title?:when{
                i!=0 -> ""
                data.calendarAsOf.isEmpty() -> "同期待ち"
                data.events.isEmpty() -> "予定なし"
                else -> "本日の予定は終了"
            }
            events[i].setOnClickListener {source.performClick()}
        }
        eta.text=list.firstOrNull()?.let {
            val m=ChronoUnit.MINUTES.between(minute,it.start)
            when{
                it.allDay -> ""
                m<=0 -> "進行中"
                m>=100 -> "あと${m/60}h${m%60}m"
                else -> "あと $m 分"
            }
        }?:""
        val open=data.tasks.filterNot {it.done}
        timerLabel(null)
        count.setOnClickListener {taskSheet()}
        tasks.forEachIndexed {i,v->
            val task=open.getOrNull(i)
            v.text=task?.title?:when{
                i!=0 -> ""
                data.tasksAsOf.isEmpty() -> "同期待ち"
                data.tasks.isEmpty() -> "今日のタスクはありません"
                else -> "すべて完了"
            }
            val info=mins[i]
            info.text=when{
                task==null -> ""
                task.subtasks.isNotEmpty() -> task.progress
                task.minutes>0 -> "${task.minutes} 分"
                else -> "›"
            }
            info.setTextColor(if(task!=null && task.subtasks.isNotEmpty()) sage else muted)
            info.setTextSize(TypedValue.COMPLEX_UNIT_PX,if(info.text.length>5) 14f else 18f)
            v.setOnClickListener {taskSheet(task)}
            info.setOnClickListener {taskSheet(task)}
        }
    }
}
