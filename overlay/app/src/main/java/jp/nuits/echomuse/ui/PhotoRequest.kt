package jp.nuits.echomuse.ui

/** Deliberately narrow: a mention of a photo is not consent to upload it. */
internal object PhotoRequest {
    const val WINDOW_MS=10_000L

    // Match the full local utterance. A visual question, quote or refusal is not a shutter command.
    private val shutter=Regex(
        """(?:ねえ|じゃあ|今から|今|お願い|ミューズ|ミュース|Muse)?(?:今)?(?:もう)?(?:一枚|1枚)?(?:写真|しゃしん|シャシン)(?:を|が)?(?:もう)?(?:一枚|1枚)?(?:撮|と)(?:りたい(?:です|な|んだけど|んですが)?|って(?:ください|下さい|くれる|もらえる|ほしい|欲しい|よ|ね|みて)?)|(?:カメラで)?撮影して(?:ください|くれる)?|シャッター(?:を)?(?:切って|押して)(?:ください)?"""
    )
    fun wantsShot(raw:String):Boolean {
        val q=java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFKC)
            .replace(Regex("""[\s　、。！？!?,.]+"""),"")
        return shutter.matches(q)
    }
    private val request=Regex(
        """(?:今の?|この|目の前の)?(?:写真|画像|カメラ|映像|紙|紙の数字|紙に書いてある数字|紙に書かれた数字|文字|数字|これ|ここ|手元|目の前|私の手|僕の手|俺の手)?(?:に|には|で|の|が|は|を|って|にある|に書いてある|に書かれた)?(?:何が(?:映って|写って|見えて|書いてあって|書かれて)(?:い)?(?:る|ます)|何が見え(?:る|ます)|何が書いてあ(?:る|ります)|何を持って(?:い)?(?:る|ます)|見え(?:る|ます)|写って(?:い)?る|映って(?:い)?る)(?:か|の|かな|か教えて)?"""
    )
    private val read=Regex(
        """(?:今の?|この)?(?:紙|紙の数字|紙に書いてある数字|紙に書かれた数字|写真|画像|文字|数字|これ|手元|カメラ|カメラの映像|写真の文字|紙に書いてある文字|紙の文字)(?:を|で|に書いてあるのを)?(?:見て|見せて|読んで|読み取って|確認して|説明して|何て書いてある|なんて書いてある)(?:みて|ください|くれる|もらえる)?"""
    )
    private val what=Regex("""(?:この写真|この画像|これ)(?:は|って)?(?:何|なに|なんだ|なん)(?:ですか|なの|だろう|かな|かわかる|か分かる)?""")
    private val pointing=Regex("これ|コレ|この|コノ|手に持って|手元の|目の前の|映ってる|写ってる")
    private val shopping=Regex("(?:どこ|何処|ドコ|どちら|どの店).{0,10}(?:買|かえる|売|うって|手に入|購入)")
    private val blocked=Regex("ほしくない|欲しくない|見てない|使わず|不要|メイン|メモ|記録|タスク|予定|送ら|送信しな|見ない|撮ら|なしで|禁止|やめ|使わな|写真なし|カメラなし|買い物リスト|言った|言って|聞いた|聞いて|という|翻訳|引用")
    private val fillers=Regex("^(?:えーっと|えっと|えーと|あのさ|あの|ねえ|ねぇ|ちょっと|じゃあ|あっ|あ|はい|うん|ミューズ|[Mm]use)+")
    fun accepts(raw:String):Boolean {
        val q=java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFKC)
            .replace(Regex("""[\s\p{P}\p{Cf}…]+"""),"").replaceFirst(fillers,"")
        if(q.isEmpty() || q.length>64 || blocked.containsMatchIn(q))return false
        if(q in setOf("見える","見えますか","見えるか","見えるかな","見えるの"))return false
        val purchase=shopping.find(q)
        if(purchase!=null && pointing.containsMatchIn(q.take(purchase.range.first)))return true
        if(q.startsWith("写真を見て") && purchase!=null)return true
        return request.matches(q) || read.matches(q) || what.matches(q)
    }
}
