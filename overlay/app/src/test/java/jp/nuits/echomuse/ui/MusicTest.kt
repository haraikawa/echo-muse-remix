package jp.nuits.echomuse.ui

import org.junit.Assert.*
import org.junit.Test

class MusicTest {
    private val song=Song("012345678901234567890123","曲","歌手","アルバム",245,"フォルダ","flac")
    @Test fun readIndex(){
        val rows=parseSongs("""[["012345678901234567890123","曲","歌手","アルバム",245,"フォルダ","flac"]]""")
        assertEquals(song,rows.single())
        assertEquals("4:05",musicTime(song.seconds))
    }
    @Test fun rejectPaths(){
        assertTrue(runCatching {parseSongs("""[["../track","曲","","",0,"","mp3"]]""")}.isFailure)
    }
    @Test fun selectionOrder(){
        val list=listOf(song,song.copy(id="second"),song.copy(id="third"))
        val mix=musicOrder(list,list[1],true)
        assertEquals(list[1],mix.first())
        assertEquals(list.toSet(),mix.toSet())
        assertEquals(list,musicOrder(list,list[1],false))
        assertTrue(musicOrder(emptyList(),null,true).isEmpty())
    }
}
