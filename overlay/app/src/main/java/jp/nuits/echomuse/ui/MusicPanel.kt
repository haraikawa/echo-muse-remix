package jp.nuits.echomuse.ui

import android.app.AlertDialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.widget.*
import jp.nuits.echomuse.R
import kotlinx.coroutines.CoroutineScope
import java.time.LocalTime

internal class MusicPanel(private val host:MainActivity,scope:CoroutineScope,private val desk:DeskPanel):FrameLayout(host){
    private var dark=false
    private val paper get()=Color.parseColor(if(dark)"#202421" else "#fffefa")
    private val ink get()=Color.parseColor(if(dark)"#eeeae3" else "#242a26")
    private val green get()=Color.parseColor(if(dark)"#abd4b9" else "#38674f")
    private val muted get()=Color.parseColor(if(dark)"#b6beb8" else "#686f68")
    private val soft get()=Color.parseColor(if(dark)"#343e37" else "#edf1ea")
    private val font=resources.getFont(R.font.biz_udp)
    private var page="再生中"
    private var filter=""
    private var group="曲"
    private var offset=0
    private var seek:SeekBar?=null
    private var elapsed:TextView?=null
    private var clock:TextView?=null
    private var volume=false
    private var dragging=false
    private var preview=false
    private val player=MusicPlayer(host,scope){render()}
    private val mini=FrameLayout(host)
    private val miniName=TextView(host)
    private val miniState=TextView(host)
    private var showBanner=false
    private var hideAt=Long.MAX_VALUE
    private fun hidePausedBanner(){
        if(android.os.SystemClock.elapsedRealtime()<hideAt)return
        hideAt=Long.MAX_VALUE
        showBanner=false
        mini.visibility=GONE
        host.compactMuse(false)
    }
    private val miniPause=TextView(host)
    private val miniNext=TextView(host)
    private fun View.place(x:Int,y:Int,w:Int,h:Int,parent:FrameLayout=this@MusicPanel){
        parent.addView(this,LayoutParams(w,h).apply {leftMargin=x;topMargin=y})
    }
    private fun round(color:Int,r:Int=12)=GradientDrawable().apply {setColor(color);cornerRadius=r.toFloat()}
    init{
        visibility=GONE;isClickable=true
        mini.place(647,382,289,85,desk)
        mini.isClickable=true
        mini.visibility=GONE
        miniState.place(13,6,148,30,mini)
        miniName.place(13,36,148,42,mini)
        miniPause.place(163,11,62,62,mini)
        miniNext.place(225,11,62,62,mini)
        miniState.typeface=font
        miniState.gravity=Gravity.START or Gravity.CENTER_VERTICAL
        miniState.setTextSize(TypedValue.COMPLEX_UNIT_PX,15f)
        mini.setOnClickListener {open()}
        for(v in listOf(miniName,miniPause,miniNext)){
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX,21f)
            v.gravity=Gravity.CENTER;v.maxLines=1;v.ellipsize=TextUtils.TruncateAt.END
        }
        miniName.gravity=Gravity.START or Gravity.CENTER_VERTICAL;miniName.typeface=font
        miniName.setTextSize(TypedValue.COMPLEX_UNIT_PX,19f)
        miniPause.setOnClickListener {player.toggle()}
        miniPause.setOnLongClickListener {
            showBanner=false
            player.stop()
            Toast.makeText(host,"再生を停止しました",Toast.LENGTH_SHORT).show()
            true
        }
        miniNext.contentDescription="次の曲"
        miniNext.text="▶▏"
        miniNext.setOnClickListener {player.adjacent(1)?.let {player.select(it)}}
    }
    fun open(){
        visibility=VISIBLE
        if(preview)dark=!dark
        preview=false;volume=false;filter="";offset=0
        page=if(player.current!=null || (player.library.isEmpty() && host.getSharedPreferences("music",0).contains("id"))) "再生中" else "ライブラリ"
        if(player.library.isEmpty())player.refresh()
        render()
    }
    fun back(){
        when{
            volume->volume=false
            filter.isNotEmpty()->{filter="";offset=0}
            page!="再生中" && player.current!=null ->page="再生中"
            else->{visibility=GONE;return}
        }
        render()
    }
    fun close()=player.close()
    fun call(active:Boolean)=player.call(active)
    fun sync(night:Boolean,asleep:Boolean){
        if(asleep)visibility=GONE
        if(dark!=(night!=preview)){dark=night!=preview;render()}
    }
    fun tick(){
        if(hideAt!=Long.MAX_VALUE)hidePausedBanner()
        if(player.playing && player.seconds%10==0)player.save()
        if(visibility!=VISIBLE)return
        val now=LocalTime.now().toString().take(5)
        if(clock?.text!=now)clock?.text=now
        if(!dragging && page=="再生中"){
            val time=musicTime(player.seconds)
            if(elapsed?.text!=time)elapsed?.text=time
            seek?.progress=player.seconds
        }
    }
    private fun box(label:String,x:Int,y:Int,w:Int,h:Int,size:Int=19,col:Int=ink,bg:Int=Color.TRANSPARENT,
                    left:Boolean=false,action:(()->Unit)?=null):TextView{
        return TextView(host).apply {
            typeface=font
            text=label;gravity=if(left) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX,size.toFloat());setTextColor(col)
            maxLines=1;ellipsize=TextUtils.TruncateAt.END
            if(bg!=Color.TRANSPARENT)background=round(bg)
            if(action!=null)setOnClickListener {action()}
            place(x,y,w,h)
        }
    }
    private fun slider(x:Int,y:Int,w:Int,maxValue:Int,v:Int,volumeBar:Boolean):SeekBar{
        return SeekBar(host).apply {
            max=maxValue.coerceAtLeast(1);progress=v
            progressTintList=ColorStateList.valueOf(green);thumbTintList=ColorStateList.valueOf(green)
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(bar:SeekBar){dragging=true}
                override fun onProgressChanged(bar:SeekBar,value:Int,user:Boolean){
                    if(user)if(volumeBar)player.adjust(value) else elapsed?.text=musicTime(value)
                }
                override fun onStopTrackingTouch(bar:SeekBar){
                    dragging=false
                    if(volumeBar){volume=false;render()}else player.seek(progress)
                }
            })
            place(x,y,w,64)
        }
    }
    private fun render(){
        val p=player
        val s=p.current
        if(p.playing || p.loading)showBanner=true
        val show=showBanner && s!=null
        if(!show || p.playing || p.loading || p.autoResumePending){
            hideAt=Long.MAX_VALUE
        }else if(hideAt==Long.MAX_VALUE){
            hideAt=android.os.SystemClock.elapsedRealtime()+30_000L
        }
        if(show!=(mini.visibility==VISIBLE)){
            host.compactMuse(show)
            mini.visibility=if(show)VISIBLE else GONE
        }
        miniState.setTextColor(green)
        miniState.text=when{
            p.loading->"読み込み中…"
            p.playing->"♪  再生中"
            p.status.isNotEmpty()->"再試行"
            else->"一時停止中"
        }
        miniPause.background=round(green,31)
        miniPause.contentDescription=if(p.playing)"一時停止、長押しで停止" else "再生、長押しで停止"
        mini.background=round(soft)
        miniName.text=s?.title
        miniName.setTextColor(ink);miniPause.setTextColor(paper);miniNext.setTextColor(green)
        miniPause.text=if(p.loading)"…" else if(p.playing)"Ⅱ" else "▶"
        if(visibility!=VISIBLE)return
        removeAllViews();dragging=false
        setBackgroundColor(paper)
        box("‹",6,2,66,65,32){back()}
        box(page,78,2,157,65,23,left=true)
        box("Music",237,2,232,65,16,muted,left=true)
        box(if(page=="ライブラリ")"更新" else "ライブラリ",483,2,153,65,19){
            if(page=="ライブラリ")p.refresh() else {page="ライブラリ";filter="";offset=0;render()}
        }
        box("音量 "+p.volume,638,2,120,65,18){volume=!volume;render()}
        box(if(dark)"☀" else "☾",762,2,66,65,26){
            dark=!dark;preview=!preview;render()
        }.typeface=Typeface.DEFAULT
        clock=box("",833,2,115,65,24)
        box("",0,69,960,1,bg=soft)
        if(page=="再生中" && s!=null)nowPlaying(s) else browse()
        if(volume){
            box("",523,70,360,85,bg=soft){}
            slider(532,80,340,100,p.volume,true)
        }
        tick()
    }
    private fun nowPlaying(s:Song){
        val p=player
        box("♫",32,101,348,348,90,green,soft).typeface=Typeface.DEFAULT
        p.cover?.let {bitmap->
            ImageView(host).apply {
                setImageBitmap(bitmap);scaleType=ImageView.ScaleType.CENTER_CROP
                background=round(soft);clipToOutline=true
                place(32,101,348,348)
            }
        }
        box(s.title,420,93,504,60,33,left=true){
            AlertDialog.Builder(host).setMessage(s.title+"\n"+s.detail+"\n"+s.folder+"　"+s.format.uppercase())
                .setPositiveButton("閉じる",null).show()
        }
        box(p.status.ifEmpty {if(p.loading)"読み込み中…" else s.detail},420,150,504,40,18,muted,left=true){
            if(p.status.isNotEmpty())p.toggle()
        }
        seek=slider(404,188,535,p.duration,p.seconds,false).apply {isEnabled=p.duration>0}
        elapsed=box("",420,230,80,42,16,muted,left=true)
        box(musicTime(p.duration),841,230,83,42,16,muted).gravity=Gravity.END or Gravity.CENTER_VERTICAL
        fun ctrl(label:String,x:Int,desc:String,selected:Boolean=false,job:()->Unit){
            if(label=="⤨" || label=="↻"){
                ImageButton(host).apply {
                    setImageResource(if(label=="⤨")R.drawable.music_shuffle else R.drawable.music_repeat)
                    setColorFilter(if(selected)green else ink)
                    scaleType=ImageView.ScaleType.FIT_CENTER
                    setPadding(23,23,23,23)
                    background=round(if(selected)soft else Color.TRANSPARENT)
                    contentDescription=desc
                    setOnClickListener {job()}
                    place(x,275,76,76)
                }
            }else box(label,x,275,76,76,27,ink,action=job)
                .apply {typeface=Typeface.DEFAULT;contentDescription=desc}
        }
        ctrl("⤨",414,"シャッフル",p.shuffle){p.mix()}
        ctrl("▕◀",519,"前の曲"){p.adjacent(-1)?.let {p.select(it)}}
        box(if(p.loading)"…" else if(p.playing)"Ⅱ" else "▶",631,272,82,82,32,paper){
            p.toggle()
        }.apply {background=round(green,41);typeface=Typeface.DEFAULT;contentDescription=if(p.playing)"一時停止" else "再生"}
        ctrl("▶▏",750,"次の曲"){p.adjacent(1)?.let {p.select(it)}}
        ctrl("↻",854,"1曲リピート",p.repeat){p.loop()}
        box("",420,368,504,1,bg=soft)
        box("次の曲",420,375,86,68,16,muted,left=true)
        box((if(p.repeat)s else p.adjacent(1))?.title.orEmpty(),510,375,355,68,19,left=true)
        box("›",870,375,60,68,28)
        box("",420,375,510,72){page="再生リスト";offset=0;filter="";render()}
    }
    private fun browse(){
        val p=player
        if(p.busy || p.library.isEmpty()){
            box(p.status,130,184,700,70,22,muted)
            if(!p.busy)box("再試行",350,271,260,64,20,paper,green){p.refresh()}
            return
        }
        val queue=page=="再生リスト"
        val list=ListView(host)
        fun field(s:Song)=when(group){
            "歌手"->s.artist
            "アルバム"->s.album
            else->s.folder
        }.ifBlank {"未分類"}
        val grouping=!queue && group!="曲" && group!="最近" && filter.isEmpty()
        val groups=if(grouping)p.library.groupingBy {field(it)}.eachCount().toSortedMap() else emptyMap()
        val names=groups.keys.toList()
        val songs=when{
            queue->p.queue
            group=="最近"->p.recent
            grouping->emptyList()
            filter.isNotEmpty()->p.library.filter {field(it)==filter}
            else->p.library
        }
        if(!queue && filter.isEmpty()){
            listOf("曲","歌手","アルバム","フォルダ","最近").forEachIndexed {i,k->
                box(k,25+i*145,76,140,60,18,if(k==group)green else ink,if(k==group)soft else Color.TRANSPARENT){
                    group=k;offset=0;render()
                }
            }
            box(if(p.status.isEmpty())"${p.library.size} 曲" else "更新失敗",755,76,180,60,17,muted)
        }else{
            box(if(queue)"再生順　${songs.size} 曲" else filter,30,76,890,60,20,green,left=true)
        }
        if(!grouping && songs.isEmpty())box("再生履歴はありません",100,180,760,80,19,muted)
        val adapter=object:BaseAdapter(){
            override fun getCount()=if(grouping)names.size else songs.size
            override fun getItem(pos:Int):Any=if(grouping)names[pos] else songs[pos]
            override fun getItemId(pos:Int)=pos.toLong()
            override fun getView(pos:Int,recycled:View?,parent:ViewGroup):View{
                val row=recycled as? LinearLayout ?: LinearLayout(host).apply {
                    orientation=LinearLayout.HORIZONTAL
                    gravity=Gravity.CENTER_VERTICAL
                    layoutParams=AbsListView.LayoutParams(-1,80)
                    for((w,size) in listOf(485 to 20,295 to 16,110 to 16)){
                        addView(TextView(host).apply{
                            typeface=font;maxLines=1;ellipsize=TextUtils.TruncateAt.END
                            gravity=Gravity.CENTER_VERTICAL
                            setPadding(12,0,12,0)
                            setTextSize(TypedValue.COMPLEX_UNIT_PX,size.toFloat())
                        },LinearLayout.LayoutParams(w,-1))
                    }
                }
                val song=songs.getOrNull(pos)
                val chosen=song!=null && song==p.current
                val cols=if(song==null)listOf(names[pos],"${groups[names[pos]]} 曲","›")
                    else listOf(song.title,song.detail,if(song.seconds>0)musicTime(song.seconds) else song.format)
                cols.forEachIndexed {i,t->
                    (row.getChildAt(i) as TextView).apply {text=t;setTextColor(if(chosen)green else if(i==0)ink else muted)}
                }
                row.background=round(if(chosen)soft else paper)
                return row
            }
        }
        list.adapter=adapter
        list.isFastScrollEnabled=true
        list.setOnItemClickListener {_,_,pos,_->
            if(grouping){filter=names[pos];offset=0;render()}
            else{
                val song=songs[pos]
                page="再生中";filter="";offset=0
                if(queue)p.select(song) else p.choose(song,songs)
            }
        }
        list.setOnScrollListener(object:AbsListView.OnScrollListener{
            override fun onScrollStateChanged(v:AbsListView,state:Int){}
            override fun onScroll(v:AbsListView,first:Int,count:Int,total:Int){if(count>0)offset=first}
        })
        list.place(24,145,912,335)
        list.setSelection(if(queue && offset==0)songs.indexOf(p.current).coerceAtLeast(0) else offset)
    }
}
