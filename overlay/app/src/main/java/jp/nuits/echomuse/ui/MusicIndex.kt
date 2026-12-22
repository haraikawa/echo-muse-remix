package jp.nuits.echomuse.ui

import java.text.Normalizer

private val spaces=Regex("""[\s　]+""")
internal fun musicFold(raw:String)=Normalizer.normalize(raw,Normalizer.Form.NFKC)
    .lowercase().trim().replace(spaces," ").map {
        if(it in 'ァ'..'ヶ')it-96 else it
    }.joinToString("")

// Only use explicit readings. Guessing an unknown name from its first kanji is unreliable.
private val readings=mapOf(
    "米津玄師" to "よねづけんし", "宇多田ひかる" to "うただひかる",
    "yoasobi" to "よあそび", "mr.children" to "みすちる",
    "official髭男dism" to "おふぃしゃるひげだんでぃずむ",
    "aimer" to "えめ", "椎名林檎" to "しいなりんご", "藤井風" to "ふじいかぜ"
)
private val rowStarts="ぁかさたなはまゃらゎ"
private const val kana="あかさたなはまやらわ"
private const val order=kana+"ABCDEFGHIJKLMNOPQRSTUVWXYZ漢#"
private val decorate=Regex("""^[「『【（("'‘“\s]+""")
internal fun musicKey(name:String):String {
    val value=musicFold(name).replaceFirst(decorate,"")
    val key=readings[value] ?: value
    val c=key.firstOrNull() ?: '#'
    val letter=when(c){
        in 'ぁ'..'ゖ'->kana[rowStarts.indexOfLast {it<=c}]
        in 'a'..'z'->c.uppercaseChar()
        else->if(Character.UnicodeScript.of(c.code)==Character.UnicodeScript.HAN)'漢' else '#'
    }
    return order.indexOf(letter).toChar()+key
}
internal fun musicLetter(key:String)=order[key.first().code]

internal class MusicIndex(items:List<Song>){
    private class Entry(val song:Song){
        val key=musicKey(song.title)
        val title=musicFold(song.title)
        val artist=musicFold(song.artist)
        val fields=listOf(title,artist,musicFold(song.album),musicFold(song.folder))
        val text=(fields+fields.mapNotNull {readings[it]}).joinToString(" ")
    }
    private val entries=items.map(::Entry).sortedBy {it.key}
    val sorted=entries.map {it.song}
    val letters=entries.map {musicLetter(it.key)}
    fun forPlayback(raw:String):List<Song>{
        val q=musicFold(raw)
        if(q.isEmpty())return sorted
        val artistTracks=entries.filter {it.artist==q || readings[it.artist]==q}
        return if(artistTracks.isEmpty())find(raw) else artistTracks.map {it.song}
    }
    fun find(raw:String):List<Song>{
        val q=musicFold(raw)
        if(q.isEmpty())return sorted
        val terms=q.split(" ").distinct()
        val matches=entries.filter {e->terms.all {it in e.text}}
        return matches.sortedBy {e->when{
            e.title==q->0
            e.artist==q || readings[e.artist]==q->1
            q in e.fields->2
            e.title.startsWith(q)->3
            else->4
        }}.map {it.song}
    }
}
internal fun musicRailPosition(y:Float,height:Int,count:Int):Float {
    require(count>0)
    return ((y-22f)/(height-44).coerceAtLeast(1)*count-.5f).coerceIn(0f,count-1f)
}
internal enum class MusicOp { FIND,PLAY,MIX,NEXT,STOP,AGAIN,RESUME,PREVIOUS,INFO }
internal data class MusicCommand(val op:MusicOp,val query:String="")
private val ask=Regex("""(?:音楽で|音楽を|音楽検索[ 、]?)?(.+?)(?:の曲|の音楽|の楽曲)?(?:を|で)?(シャッフル(?:で)?(?:再生して|かけて)?|検索して|探して|さがして|再生して|かけて|掛けて)(?:ください)?""")
internal fun musicSpeech(text:String,dictating:Boolean=false):MusicCommand? {
    val q=text.trim().trimEnd('。','！','!','、','.').trim()
    if(q.isBlank() || q.length>100 || q.endsWith("？") || q.endsWith("?"))return null
    when(q){
        "次の曲","次の曲にして","次の曲かけて"->return MusicCommand(MusicOp.NEXT)
        "音楽止めて","音楽を止めて","音楽を一時停止して"->return MusicCommand(MusicOp.STOP)
        "音楽を再開して","音楽再開して"->return MusicCommand(MusicOp.RESUME)
        "この曲もう一回","この曲をもう一回"->return MusicCommand(MusicOp.AGAIN)
    }
    val m=ask.matchEntire(q) ?: return if(dictating)MusicCommand(MusicOp.FIND,q) else null
    val term=m.groupValues[1].trim().trim('「','」','、')
    if(term.endsWith("電話") || term.endsWith("声") || term.endsWith("鍵"))return null
    val verb=m.groupValues[2]
    val find=verb in listOf("検索して","探して","さがして")
    if(term.isEmpty() || (!dictating && find && !q.startsWith("音楽") &&
        !q.contains("曲") && !q.contains("楽曲")))return null
    return MusicCommand(if(find)MusicOp.FIND else if(verb.startsWith("シャッフル"))MusicOp.MIX else MusicOp.PLAY,term)
}
