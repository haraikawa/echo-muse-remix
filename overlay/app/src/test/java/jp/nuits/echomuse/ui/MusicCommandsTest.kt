package jp.nuits.echomuse.ui

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MusicCommandsTest {
    @Test fun commands(){
        assertEquals(setOf("music.play","music.search","music.control","music.nowplaying"),MusicCommands.specs().keys)
        assertEquals(MusicOp.INFO,MusicCommands.parse("music.nowplaying",JSONObject())?.op)
        for(a in listOf("next","previous","pause","resume","restart"))
            assertNotNull(MusicCommands.parse("music.control",JSONObject().put("action",a)))
        assertEquals(MusicCommand(MusicOp.MIX,""),MusicCommands.parse("music.play",JSONObject().put("query","*").put("shuffle",true)))
        assertEquals(MusicCommand(MusicOp.FIND,"曲"),MusicCommands.parse("music.search",JSONObject().put("query","曲")))
    }
    @Test fun advertisedNamesRoundTrip(){
        val specs=MusicCommands.specs()
        for((name,spec) in specs){
            assertEquals(name.lowercase(),name)
            val args=JSONObject()
            for(key in spec.getJSONObject("required").keys())
                args.put(key,if(key=="action")"pause" else "歌手")
            assertNotNull(name,MusicCommands.parse(name,args))
            assertNotNull(name,MusicCommands.parse(name.lowercase(),args))
        }
        for(alias in listOf("music.nowplaying","music.nowPlaying")){
            assertEquals(MusicOp.INFO,MusicCommands.parse(alias,JSONObject())?.op)
            assertNull(MusicCommands.parse(alias,JSONObject().put("query","x")))
        }
        assertNull(MusicCommands.parse("music.unknown",JSONObject()))
    }
    @Test fun reject(){
        val p=JSONObject().put("query","曲")
        assertNull(MusicCommands.parse("music.play",JSONObject().put("query"," ")))
        assertNull(MusicCommands.parse("music.play",JSONObject().put("query","*")))
        assertNull(MusicCommands.parse("music.play",JSONObject().put("query",9)))
        assertNull(MusicCommands.parse("music.nowplaying",p))
        assertNull(MusicCommands.parse("music.control",JSONObject().put("action","delete")))
        assertNull(MusicCommands.parse("music.play",p.put("shuffle","true")))
        assertNull(MusicCommands.parse("music.search",p.put("shuffle",true)))
        assertNull(MusicCommands.parse("music.play",p.put("url","invalid")))
    }
    @Test fun limited(){
        val song=Song("private","Title","artist","album",5,"private","mp3")
        val result=MusicCommands.results(List(10){song})
        assertEquals(5,result.getJSONArray("matches").length())
        assertEquals(10,result.getInt("count"))
        assertFalse(result.toString().contains("private"))
    }
}
