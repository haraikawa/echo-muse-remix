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
import kotlinx.coroutines.*
import org.json.JSONObject
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import jp.nuits.echomuse.service.EchoMuseRuntime
import jp.nuits.echomuse.service.ScreenStage
import java.time.LocalTime

internal class MusicPanel(private val host:MainActivity,private val scope:CoroutineScope,private val desk:DeskPanel):FrameLayout(host){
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
    private var searching=false
    private var query=""
    private var focusSearch=false
    private var dictating=false
    private var commanded=false
    private var spoken:MusicCommand?=null
    private var pending:MusicCommand?=null
    private var findJob:Job?=null
    private val player=MusicPlayer(host,scope){render();post {finishRequest()}}
    private fun dismissKeys(){
        host.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken,0)
    }
    private fun notice(message:String){
        Toast.makeText(host,message,Toast.LENGTH_SHORT).show()
    }
    private fun voiceSearch(){
        dismissKeys()
        dictating=true
        notice("曲名や歌手名を話して、通話を終了してください")
        EchoMuseRuntime.startVoiceCall(true)
        postDelayed({if(EchoMuseRuntime.state.value.effectiveStage!=ScreenStage.CALL)dictating=false},15000)
    }
    internal suspend fun handleMusic(req:MusicCommand,active:()->Boolean):JSONObject {
        if(!active())return MusicCommands.error("voice_call_required")
        val p=player
        if(p.library.isEmpty() && !p.busy)p.refresh()
        while(p.busy && active())delay(50)
        if(!active())return MusicCommands.error("voice_call_required")
        if(p.library.isEmpty())return MusicCommands.error("library_unavailable")
        val current=p.current
        if(req.op==MusicOp.INFO){
            val state=when {
                current==null->"idle"
                p.autoResumePending->"paused_for_call"
                p.playing->"playing"
                else->"paused"
            }
            val data=JSONObject().put("state",state)
            if(current!=null)data.put("track",MusicCommands.track(current))
            return MusicCommands.ok(data)
        }
        val result=JSONObject()
        if(req.op in listOf(MusicOp.PLAY,MusicOp.MIX,MusicOp.FIND)){
            val hits=if(req.op==MusicOp.FIND)p.index.find(req.query) else p.index.forPlayback(req.query)
            if(req.op==MusicOp.FIND){
                if(!commanded || spoken?.op==MusicOp.FIND)spoken=req
                commanded=true
                dictating=false
                return MusicCommands.ok(MusicCommands.results(hits))
            }
            if(hits.isEmpty()){
                if(!commanded)spoken=null
                commanded=true
                return MusicCommands.error("no_matches")
            }
            result.put("count",hits.size)
        }else if(current==null)return MusicCommands.error("no_current_track")
        commanded=true
        dictating=false
        spoken=req
        notice("通話終了後にEchoの音楽を操作します")
        return MusicCommands.ok(result.put("delivery","queued_after_call").put("action",req.op.name.lowercase()))
    }
    private fun finishRequest(){
        val req=pending ?: return
        if(player.busy || EchoMuseRuntime.state.value.effectiveStage==ScreenStage.CALL)return
        pending=null
        val p=player
        if(p.library.isEmpty()){notice(p.status);return}
        when(req.op){
            MusicOp.STOP->if(p.playing || p.loading)p.toggle()
            MusicOp.PREVIOUS->p.adjacent(-1)?.let {p.select(it)}
            MusicOp.NEXT->p.adjacent(1)?.let {p.select(it)}
            MusicOp.RESUME->if(!p.playing && !p.loading)p.toggle()
            MusicOp.AGAIN->p.current?.let {p.select(it)}
            else->{
                val hits=if(req.op==MusicOp.FIND)p.index.find(req.query) else p.index.forPlayback(req.query)
                if(req.op==MusicOp.FIND || hits.isEmpty()){
                    visibility=VISIBLE
                    volume=false;page="ライブラリ";filter="";offset=0
                    searching=true;query=req.query;focusSearch=false
                    render()
                }else{
                    searching=false;page="再生中";filter="";offset=0
                    p.playAll(hits,req.op==MusicOp.MIX)
                }
            }
        }
    }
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
        EchoMuseRuntime.musicPanel=this
        scope.launch {
            var last=""
            EchoMuseRuntime.state.collect {state->
                if(state.effectiveStage!=ScreenStage.CALL){last="";return@collect}
                val text=state.heardText.removePrefix("自分　")
                if(text.isBlank() || last==text || state.heardText==text)return@collect
                last=text
                if(commanded || text.contains("Spotify",true) || text.contains("スポティファイ"))return@collect
                val cmd=musicSpeech(text,dictating) ?: return@collect
                dictating=false
                spoken=cmd
                notice(if(cmd.op==MusicOp.FIND)"通話終了後に検索します" else "通話終了後に音楽を操作します")
            }
        }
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
        searching=false;preview=false;volume=false;filter="";offset=0
        page=if(player.current!=null || (player.library.isEmpty() && host.getSharedPreferences("music",0).contains("id"))) "再生中" else "ライブラリ"
        if(player.library.isEmpty())player.refresh()
        render()
    }
    fun back(){
        when{
            volume->volume=false
            searching->{dismissKeys();searching=false;offset=0}
            filter.isNotEmpty()->{filter="";offset=0}
            page!="再生中" && player.current!=null ->page="再生中"
            else->{visibility=GONE;return}
        }
        render()
    }
    fun close(){
        if(EchoMuseRuntime.musicPanel===this)EchoMuseRuntime.musicPanel=null
        player.close()
    }
    fun call(active:Boolean){
        if(active){
            dismissKeys()
            commanded=false
            spoken=null
        }else{
            dictating=false
            spoken?.let {
                pending=it
                if(it.op==MusicOp.STOP)player.cancelResume()
            }
            spoken=null
        }
        player.call(active)
        if(!active && pending!=null){
            if(player.library.isEmpty())player.refresh()
            finishRequest()
        }
    }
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
        findJob?.cancel()
        removeAllViews();dragging=false
        setBackgroundColor(paper)
        box("‹",6,2,66,65,32){back()}
        box(page,78,2,157,65,23,left=true)
        if(page=="ライブラリ"){
            box(if(searching)"閉じる" else "検索",235,6,105,56,18,green,soft){
                searching=!searching;focusSearch=searching
                if(!searching)dismissKeys()
                query="";offset=0;filter="";volume=false;render()
            }
            box("音声検索",349,6,125,56,18,green,soft){voiceSearch()}
        }else box("Music",237,2,232,65,16,muted,left=true)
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
            else if(!p.loading && s.artist.isNotBlank())openArtist(s.artist)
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
    private fun openArtist(name:String){
        dismissKeys()
        searching=false;volume=false;page="ライブラリ"
        group="歌手";filter=name;offset=0
        render()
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
        val grouping=!searching && !queue && group!="曲" && group!="最近" && filter.isEmpty()
        val groups=if(grouping)p.library.groupingBy {field(it)}.eachCount().toSortedMap() else emptyMap()
        val names=groups.keys.sortedBy {musicKey(it)}
        var songs=when{
            searching->p.index.find(query)
            queue->p.queue
            group=="最近"->p.recent
            grouping->emptyList()
            filter.isNotEmpty()->p.library.filter {field(it)==filter}
            else->p.index.sorted
        }
        fun playButtons(){
            fun start(mix:Boolean){
                if(songs.isEmpty() || findJob?.isActive==true)return
                if(searching)dismissKeys()
                searching=false;filter="";offset=0;page="再生中";volume=false
                p.playAll(songs,mix)
            }
            box("全曲再生",624,76,144,60,19,paper,green){start(false)}
            box("シャッフル",778,76,158,60,19,green,soft){start(true)}
        }
        if(searching){
            playButtons()
        }else if(!queue && filter.isEmpty()){
            listOf("曲","歌手","アルバム","フォルダ","最近").forEachIndexed {i,k->
                box(k,25+i*145,76,140,60,18,if(k==group)green else ink,if(k==group)soft else Color.TRANSPARENT){
                    group=k;offset=0;render()
                }
            }
            box(if(p.status.isEmpty())"${p.library.size} 曲" else "更新失敗",755,76,180,60,17,muted)
        }else{
            if(queue)box("再生順　"+songs.size+" 曲",30,76,890,60,20,green,left=true)
            else{
                box(filter,32,76,460,60,21,ink,left=true)
                box(songs.size.toString()+" 曲",494,76,118,60,17,muted)
                playButtons()
            }
        }
        if(!searching && !grouping && songs.isEmpty())box("再生履歴はありません",100,180,760,80,19,muted)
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
                val artistCell=row.getChildAt(1) as TextView
                if(searching && song!=null && song.artist.isNotBlank()){
                    artistCell.text=song.artist+"  ›"
                    artistCell.setTextColor(green)
                    artistCell.setOnClickListener {if(findJob?.isActive!=true)openArtist(song.artist)}
                }else{
                    artistCell.setOnClickListener(null)
                    artistCell.isClickable=false
                }
                row.background=round(if(chosen)soft else paper)
                return row
            }
        }
        list.adapter=adapter
        list.isFastScrollEnabled=false
        list.setOnItemClickListener {_,_,pos,_->
            if(grouping){filter=names[pos];offset=0;render()}
            else{
                val song=songs[pos]
                if(searching){dismissKeys();searching=false}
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
        if(searching){
            val count=box(songs.size.toString()+" 曲",504,76,112,60,17,muted)
            val input=EditText(host).apply {
                typeface=font;setSingleLine();setText(query);setSelection(length())
                hint="曲名・歌手・アルバム・フォルダ"
                imeOptions=EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                setTextColor(ink);setHintTextColor(muted);setTextSize(TypedValue.COMPLEX_UNIT_PX,20f)
                background=round(soft);setPadding(18,0,12,0)
                setOnEditorActionListener {_,_,_->dismissKeys();true}
                place(24,76,395,60)
            }
            val none=box("一致する曲がありません",100,184,760,60,20,muted)
            none.visibility=if(songs.isEmpty())VISIBLE else GONE
            box("消去",420,76,84,60,18,muted){input.setText("");input.requestFocus()}
            input.addTextChangedListener(object:android.text.TextWatcher{
                override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
                override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
                override fun afterTextChanged(s:android.text.Editable?){
                    query=s.toString()
                    findJob?.cancel()
                    list.isEnabled=false
                    val q=query
                    val index=p.index
                    findJob=scope.launch {
                        delay(110)
                        songs=withContext(Dispatchers.Default){index.find(q)}
                        count.text=songs.size.toString()+" 曲"
                        none.visibility=if(songs.isEmpty())VISIBLE else GONE
                        adapter.notifyDataSetChanged()
                        list.setSelection(0)
                        list.isEnabled=true
                    }
                }
            })
            if(focusSearch){
                focusSearch=false
                input.requestFocus()
                input.post {if(input.isShown)host.getSystemService(InputMethodManager::class.java).showSoftInput(input,0)}
            }
        }else if(!queue && group!="最近" && filter.isEmpty()){
            val letters=if(grouping)names.map {musicLetter(musicKey(it))} else p.index.letters
            if(letters.isNotEmpty())MusicRail(host,letters,font,paper,ink,green){
                list.setSelectionFromTop(it,0)
            }.place(0,0,134,480)
        }
    }
}
