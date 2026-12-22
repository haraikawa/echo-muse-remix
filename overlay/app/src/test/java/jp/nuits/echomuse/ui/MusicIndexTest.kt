package jp.nuits.echomuse.ui
import org.junit.Test
import org.junit.Assert.*

class MusicIndexTest {
    private val a=Song("1","アイドル","YOASOBI","LIVE",20,"名曲","flac")
    private val b=a.copy(id="2",title="Lemon",artist="米津玄師")
    private val index=MusicIndex(listOf(b,a))
    @Test fun fold(){
        for(q in listOf("よあそび","ＹＯＡＳＯＢＩ","あいどる LIVE","名曲 アイドル"))
            assertEquals(listOf(a),index.find(q))
        assertEquals(listOf(b),index.find("よねづ"))
        assertTrue(index.find("不存在").isEmpty())
    }
    @Test fun rail(){
        assertEquals("あかさたなはまやらわAZ漢#",listOf("アイ","が","じ","つ","に","ぱ","も","米津玄師","ろ","を","a","Ｚ","曲","1").map {musicLetter(musicKey(it))}.joinToString(""))
        assertEquals(listOf(a,b),index.sorted)
    }
    @Test fun gesture(){
        for(count in 1..38){
            val rows=(-20..500).map { (musicRailPosition(it.toFloat(),480,count)+.5f).toInt() }
            assertEquals((0 until count).toList(),rows.distinct())
            assertEquals(rows.sorted(),rows)
        }
    }
    @Test fun speech(){
        assertNull(musicSpeech("電話をかけて"))
        assertEquals(MusicCommand(MusicOp.MIX,"YOASOBI"),musicSpeech("YOASOBIをシャッフルで。"))
        assertEquals(MusicCommand(MusicOp.PLAY,"米津玄師"),musicSpeech("米津玄師の曲をかけて"))
        assertEquals(MusicCommand(MusicOp.FIND,"あい"),musicSpeech("あい",true))
        assertEquals(MusicCommand(MusicOp.FIND,"宇多田"),musicSpeech("音楽で宇多田を検索して"))
        assertEquals(MusicOp.NEXT,musicSpeech("次の曲")?.op)
        assertNull(musicSpeech("あい"))
        assertNull(musicSpeech("天気を検索して"))
        assertNull(musicSpeech("音楽を止めないで"))
    }
}
