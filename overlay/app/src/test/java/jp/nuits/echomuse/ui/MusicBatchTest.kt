package jp.nuits.echomuse.ui

import org.junit.Assert.*
import org.junit.Test

class MusicBatchTest {
    private val artist=listOf(
        Song("a","B","Band","First",25,"1","flac"),
        Song("b","A","Band","Second",23,"2","mp3"),
        Song("c","C","Band","Third",12,"3","mp3"))
    private val other=artist.first().copy(id="d",title="Band",artist="Other")
    @Test fun artistAcrossAlbums(){
        val index=MusicIndex(artist+other)
        assertTrue(other in index.find("band"))
        assertEquals(listOf("b","a","c"),index.forPlayback("ＢＡＮＤ").map {it.id})
        assertEquals(listOf(artist.last()),index.forPlayback("Third"))
    }
    @Test fun orderAndShuffle(){
        assertEquals(artist,musicBatch(artist,false))
        repeat(20){
            val q=musicBatch(artist,true)
            assertEquals(artist.size,q.size)
            assertEquals(artist.toSet(),q.toSet())
        }
        assertEquals(artist.take(1),musicBatch(artist.take(1),true))
        assertTrue(musicBatch(emptyList(),true).isEmpty())
    }
    @Test fun refreshKeepsOnlySelectedTracks(){
        val refreshed=(artist.drop(1)+other).associateBy {it.id}
        assertEquals(artist.drop(1).reversed(),refreshMusicOrder(artist.reversed(),refreshed))
    }
}
