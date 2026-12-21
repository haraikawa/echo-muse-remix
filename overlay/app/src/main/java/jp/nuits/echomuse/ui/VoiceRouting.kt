package jp.nuits.echomuse.ui

internal class VoiceRouting {
    private var topic=""
    private val explicit=Regex("^(?:じゃあ|では)?メインで話して[。！!、 ]*")
    private val work=Regex("仕事|タスク|案件|締め切り|納期|業務")
    fun hear(raw:String):String? {
        val text=raw.trim()
        val asked=explicit.containsMatchIn(text) && !text.contains("話してほしくない") && !text.contains("話してない")
        val body=if(asked)explicit.replaceFirst(text,"").trim() else text
        if(body.isNotEmpty())topic=body.replace(Regex("\\s+")," ").take(120)
        if(!asked && !(text.startsWith("本人です") && work.containsMatchIn(text)))return null
        return "【Echo 音声サブからの引き継ぎ】\n話題　"+topic.ifEmpty {"新規の相談"}+
            "\n次の対応　メインで続きを確認。発話の抜粋は参考情報。操作は改めて本人に確認。"
    }
}
