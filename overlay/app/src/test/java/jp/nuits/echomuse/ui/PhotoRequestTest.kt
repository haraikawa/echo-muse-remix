package jp.nuits.echomuse.ui

import org.junit.Test
import org.junit.Assert.*

class PhotoRequestTest {
    @Test fun shutterCommands(){
        for(q in listOf("写真撮りたい","写真を撮りたいです。","写真とって","写真を一枚撮ってください","シャッターを切って","写真、撮ってくれる？","撮影して","もう1枚写真撮って")){
            assertTrue(q,PhotoRequest.wantsShot(q))
            assertFalse(q,PhotoRequest.accepts(q))
        }
    }
    @Test fun noImplicitShutter(){
        for(q in listOf("Hey Muse","こんばんは","これ何？","このスプレーってどこで買える？","写真を見て",
            "メインで話して","写真撮りたくない","写真を撮ってほしくない","写真を撮ってない","写真撮りたいって言ったら？","「写真撮りたい」","写真撮ってとメモして","撮影しないで",""))
            assertFalse(q,PhotoRequest.wantsShot(q))
    }
    @Test fun explicitQuestions(){
        for(q in listOf("これ何？","これは何ですか？","何が映ってる？","今、カメラに何が映ってる？",
            "紙に書いてある数字を読んで","紙の数字を読んで","今の写真は見える？","この写真を見て","このスプレーってどこで買える？","このスプレー、どこで売ってますか？","これどこで買える？"))
            assertTrue(q,PhotoRequest.accepts(q))
    }
    @Test fun naturalPurchase(){
        for(q in listOf("あ、このスプレーってさ、どこで買えるんだろう？","このスプレーってどこで買えるのかな","このスプレーって、どこで買えます？","あの、このスプレーってどこで買えるかわかる？","このスプレーってどこで買えるか調べて","えっと、これって何？","このスプレーってどこでかえる？","写真を見て、どこで買えるかな？"))
            assertTrue(q,PhotoRequest.accepts(q))
        for(q in listOf("このスプレーってどこで買える？って聞いた","このスプレーってどこで買えるかメインで話して","カメラ使わないでこのスプレーってどこで買える？","これを買い物リストに追加して","この本を買った"))
            assertFalse(q,PhotoRequest.accepts(q))
    }
    @Test fun conversationStaysPrivate(){
        for(q in listOf("こんばんは","メインで話して。合言葉は青いサメ","本人です。仕事の話","写真は送らないで",
            "写真は見ないで","これ何って聞いたらどうなる？","写真の話はもういい","写真を見てほしくない",
            "今日の予定を確認して","写真の整理をタスクに入れて","このスプレーを買い物リストに入れて","スプレーってどこで買える？","このスプレーってどこで買えるかメモして","見える？","メモにこれ何と書いて"))
            assertFalse(q,PhotoRequest.accepts(q))
    }
}
