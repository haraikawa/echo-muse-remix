package jp.nuits.echomuse.ui

import android.content.Context
import android.media.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.*

internal fun musicTime(seconds:Int)="%d:%02d".format(seconds/60,seconds%60)
internal fun musicOrder(list:List<Song>,current:Song?,shuffle:Boolean)=
    if(!shuffle || current==null)list else listOf(current)+list.filter {it.id!=current.id}.shuffled()

internal fun musicBatch(items:List<Song>,shuffle:Boolean):List<Song> =
    if(shuffle)items.shuffled() else items.toList()

internal fun refreshMusicOrder(order:List<Song>,byId:Map<String,Song>) =
    order.mapNotNull {byId[it.id]}

internal class MusicPlayer(context:Context,private val scope:CoroutineScope,private val change:()->Unit){
    private val prefs=context.getSharedPreferences("music",0)
    private val dir=context.filesDir
    private val audio=context.getSystemService(AudioManager::class.java)
    private val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private var interrupted=false
    private var resumeAfterCall=false
    private var resumeAfterFocus=false
    val autoResumePending get()=resumeAfterCall || resumeAfterFocus
    private val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes).setOnAudioFocusChangeListener { event->
            when(event){
                AudioManager.AUDIOFOCUS_GAIN -> if(resumeAfterFocus && !interrupted){resumeAfterFocus=false;start()}
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    if(playing){resumeAfterFocus=true;pause(false)}
                }
                AudioManager.AUDIOFOCUS_LOSS -> {resumeAfterFocus=false;pause(false)}
            }
        }.build()
    private var api:MusicSource?=null
    private var player:MediaPlayer?=null
    private var prepared=false
    private var generation=0
    private var artJob:Job?=null
    private var loadJob:Job?=null
    private var wantPlay=false
    var index=MusicIndex(emptyList());private set
    var library=listOf<Song>();private set
    private var selection=listOf<Song>()
    private var scoped=false
    val recent get()=prefs.getString("recent","").orEmpty().split(",").mapNotNull {id->library.find {it.id==id}}
    var queue=listOf<Song>();private set
    var current:Song?=null;private set
    var cover:Bitmap?=null;private set
    var status="";private set
    var busy=false;private set
    var playing=false;private set
    var loading=false;private set
    var volume=prefs.getInt("volume",35);private set
    var shuffle=false;private set
    var repeat=false;private set
    private var position=prefs.getInt("pos",0)
    val seconds get()=if(prepared) (player?.currentPosition?:0)/1000 else position
    val duration get()=if(prepared) (player?.duration?:0)/1000 else current?.seconds?:0
    fun refresh(){
        if(busy)return
        busy=true;status="ライブラリを読み込み中…";change()
        scope.launch {
            try{
                val (source,items,catalog)=withContext(Dispatchers.IO){
                    val source=MusicSource(dir)
                    val tracks=source.library()
                    Triple(source,tracks,MusicIndex(tracks))
                }
                api=source
                index=catalog
                library=items
                current=items.find {it.id==(current?.id ?: prefs.getString("id",null))} ?: if(playing) current else null
                if(scoped){
                    // A library refresh must not replace an artist queue with the full library.
                    val byId=items.associateBy {it.id}
                    selection=refreshMusicOrder(selection,byId)
                    queue=refreshMusicOrder(queue,byId)
                }else{
                    selection=items
                    queue=musicOrder(selection,current,shuffle)
                }
                if(current!=null && cover==null) art(current!!)
                status=if(items.isEmpty())"Music に曲がありません" else ""
            }catch(e:Exception){status="接続できません。再試行してください"}
            busy=false;change()
        }
    }
    private fun art(s:Song){
        artJob?.cancel()
        cover=null
        artJob=scope.launch {
            val bitmap=withContext(Dispatchers.IO){runCatching{
                api?.art(s.id)?.let {BitmapFactory.decodeByteArray(it,0,it.size)}
            }.getOrNull()}
            if(s==current){cover=bitmap;change()}
        }
    }
    fun adjacent(delta:Int):Song?{
        if(queue.isEmpty())return null
        return queue[Math.floorMod(queue.indexOf(current)+delta,queue.size)]
    }
    fun playAll(items:List<Song>,mix:Boolean){
        if(items.isEmpty())return
        scoped=true
        shuffle=mix
        repeat=false
        selection=items
        queue=musicBatch(items,mix)
        select(queue.first(),0)
    }
    fun choose(song:Song,items:List<Song>){
        scoped=true
        selection=items
        queue=musicOrder(items,song,shuffle)
        if(song!=current || !playing)select(song,if(song==current)seconds else 0) else change()
    }
    fun select(song:Song,from:Int=0){
        reset()
        val n=generation
        current=song;position=from
        prefs.edit().putString("id",song.id).putInt("pos",from).apply()
        art(song)
        status="";loading=true;wantPlay=true;change()
        loadJob=scope.launch {
            try {
                val data=withContext(Dispatchers.IO){requireNotNull(api).stream(song.id)}
                if(generation!=n){data.close();return@launch}
                val mp=MediaPlayer()
                player=mp
                mp.setAudioAttributes(attributes)
                mp.setOnPreparedListener {
                    if(n!=generation)return@setOnPreparedListener
                    prepared=true;loading=false
                    if(position>0 && position<duration)mp.seekTo(position*1000)
                    if(wantPlay)start() else change()
                }
                mp.setOnCompletionListener {
                    if(n==generation) (if(repeat)song else adjacent(1))?.let {select(it)}
                }
                mp.setOnErrorListener {_,_,_->if(n==generation)failure();true}
                mp.setDataSource(data)
                mp.prepareAsync()
            }catch(e:CancellationException){throw e}
            catch(e:Exception){if(n==generation)failure()}
        }
    }
    private fun failure(){
        reset()
        audio.abandonAudioFocusRequest(focus)
        status="再生できません。タップで再試行"
        change()
    }
    private fun start(){
        if(interrupted){resumeAfterCall=true;return}
        if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
            status="音声出力を使用中です";change();return
        }
        player?.setVolume(volume/100f,volume/100f)
        player?.start()
        current?.let { s->
            val recent=(listOf(s.id)+prefs.getString("recent","").orEmpty().split(",")).distinct().take(40)
            prefs.edit().putString("recent",recent.joinToString(",")).apply()
        }
        playing=true;status="";change()
    }
    fun save(){
        if(current!=null)prefs.edit().putInt("pos",seconds).apply()
    }
    private fun pause(abandon:Boolean){
        wantPlay=false
        if(playing){player?.pause();playing=false;save()}
        if(abandon)audio.abandonAudioFocusRequest(focus)
        change()
    }
    fun cancelResume(){resumeAfterCall=false}
    fun call(active:Boolean){
        if(active==interrupted)return
        interrupted=active
        if(active){
            resumeAfterCall=playing || resumeAfterFocus || (loading && wantPlay)
            resumeAfterFocus=false
            if(resumeAfterCall)pause(true)
        }else if(resumeAfterCall){
            resumeAfterCall=false
            if(prepared)start() else if(loading)wantPlay=true
        }
    }
    fun toggle(){
        if(playing || loading){pause(true);if(loading){reset();change()};return}
        if(prepared)start() else current?.let {select(it,position)} ?: library.firstOrNull()?.let {select(it)}
    }
    fun seek(to:Int){position=to;if(prepared)player?.seekTo(to*1000);save()}
    fun adjust(v:Int){
        volume=v;player?.setVolume(v/100f,v/100f)
        prefs.edit().putInt("volume",v).apply()
    }
    fun mix(){shuffle=!shuffle;queue=musicOrder(selection,current,shuffle);change()}
    fun loop(){repeat=!repeat;change()}
    private fun reset(){
        generation++;prepared=false;playing=false;loading=false;wantPlay=false;resumeAfterFocus=false
        loadJob?.cancel()
        val old=player;player=null
        if(old!=null)CoroutineScope(Dispatchers.IO).launch {old.release()}
    }
    fun stop(){
        resumeAfterCall=false
        reset()
        position=0
        save()
        audio.abandonAudioFocusRequest(focus)
        status=""
        change()
    }
    fun close(){save();reset();audio.abandonAudioFocusRequest(focus)}
}
