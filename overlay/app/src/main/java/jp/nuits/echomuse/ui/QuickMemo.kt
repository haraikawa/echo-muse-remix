package jp.nuits.echomuse.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import jp.nuits.echomuse.R

/** One private scratchpad. No intents, account, or network required. */
internal fun MainActivity.openMemo(dark:Boolean):android.app.Dialog {
    val host=this
    val store=getSharedPreferences("quick-memo",Context.MODE_PRIVATE)
    val font=resources.getFont(R.font.biz_udp)
    fun tone(day:String,night:String)=Color.parseColor(if(dark)night else day)
    val bg=tone("#fffefa","#202120")
    val ink=tone("#292a26","#f5f3ee")
    val muted=tone("#706f69","#b4b4ac")
    val soft=tone("#edf1ea","#343e37")
    val green=tone("#38674f","#abd4b9")
    val wrap=LinearLayout(host).apply {
        orientation=LinearLayout.VERTICAL
        setBackgroundColor(bg)
        setPadding(12,6,12,8)
    }
    val bar=LinearLayout(host).apply {gravity=Gravity.CENTER_VERTICAL}
    wrap.addView(bar,-1,60)
    fun text(value:String,size:Int,color:Int)=TextView(host).apply{
        typeface=font;setTextColor(color);text=value;gravity=Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_PX,size.toFloat())
    }
    val edit=EditText(host).apply {
        typeface=font;setTextColor(ink);setHintTextColor(muted)
        background=null
        setPadding(18,8,18,8)
        gravity=Gravity.TOP or Gravity.START
        setTextSize(TypedValue.COMPLEX_UNIT_PX,24f)
        setLineSpacing(6f,1f)
        inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions=EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters=arrayOf(InputFilter.LengthFilter(MemoAppend.LIMIT))
        hint="ここにメモを入力"
        setText(store.getString("body",""))
        setSelection(length())
        showSoftInputOnFocus=false
    }
    wrap.addView(edit,LinearLayout.LayoutParams(-1,0,1f))
    val keys=LinearLayout(host).apply {orientation=LinearLayout.VERTICAL;visibility=View.GONE}
    wrap.addView(keys,-1,250)
    val dialog=android.app.Dialog(host,android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
    dialog.setContentView(wrap)
    val ime=getSystemService(InputMethodManager::class.java)
    bar.addView(text("‹  戻る",19,green).apply {setOnClickListener {dialog.dismiss()}},102,60)
    bar.addView(text("メモ",24,ink),92,60)
    val state=text("この端末に自動保存",16,muted)
    bar.addView(state,LinearLayout.LayoutParams(0,60,1f))
    fun button(title:String,action:()->Unit){
        bar.addView(text(title,18,green).apply {
            background=GradientDrawable().apply {cornerRadius=12f;setColor(soft)}
            setOnClickListener {action()}
        },LinearLayout.LayoutParams(108,54).apply {marginStart=8})
    }
    fun kana(show:Boolean){
        ime.hideSoftInputFromWindow(edit.windowToken,0)
        edit.showSoftInputOnFocus=false
        keys.visibility=if(show)View.VISIBLE else View.GONE
        edit.requestFocus()
    }
    button("かな"){kana(keys.visibility!=View.VISIBLE)}
    button("ABC"){keys.visibility=View.GONE;edit.showSoftInputOnFocus=true;edit.requestFocus();edit.post {ime.showSoftInput(edit,0)}}
    button("全消去"){
        if(edit.length()>0)AlertDialog.Builder(host).setMessage("このメモを消去しますか？")
            .setNegativeButton("戻る",null).setPositiveButton("消去"){_,_->edit.text.clear()}.show()
    }
    edit.setOnClickListener {if(!edit.showSoftInputOnFocus)kana(true)}
    edit.addTextChangedListener(object:TextWatcher{
        override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
        override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){}
        override fun afterTextChanged(s:Editable){
            store.edit().putString("body",s.toString()).apply()
            state.text="端末に保存済み　${s.length} / 8000"
        }
    })
    fun key(value:String){
        val start=minOf(edit.selectionStart,edit.selectionEnd).coerceAtLeast(0)
        val end=maxOf(edit.selectionStart,edit.selectionEnd).coerceAtLeast(0)
        val prev=if(start==0)0 else Character.offsetByCodePoints(edit.text,start,-1)
        when(value){
            "削除"->edit.text.delete(if(start==end)prev else start,end)
            "閉じる"->kana(false)
            "小゛゜"->if(start>0){
                val c=edit.text[prev]
                val group="あぁ いぃ うぅゔ えぇ おぉ かが きぎ くぐ けげ こご さざ しじ すず せぜ そぞ ただ ちぢ つっづ てで とど はばぱ ひびぴ ふぶぷ へべぺ ほぼぽ やゃ ゆゅ よょ".split(' ').find {c in it}
                if(group!=null)edit.text.replace(prev,start,group[(group.indexOf(c)+1)%group.length].toString())
            }
            else->edit.text.replace(start,end,when(value){"空白"->" ";"改行"->"\n";else->value})
        }
    }
    for((i,line) in listOf("あかさたなはまやらわ","いきしちにひみ、りを","うくすつぬふむゆるん","えけせてねへめ。れー","おこそとのほもよろ？").withIndex()){
        val row=LinearLayout(host)
        keys.addView(row,-1,50)
        for(label in line.map {it.toString()}+listOf("削除","小゛゜","空白","改行","閉じる")[i]){
            row.addView(text(label,if(label.length>1)17 else 22,if(label.length>1)green else ink).apply {
                background=GradientDrawable().apply {cornerRadius=8f;setColor(soft)}
                setOnClickListener {key(label)}
            },LinearLayout.LayoutParams(0,46,1f).apply {setMargins(2,2,2,2)})
        }
    }
    val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs,key->
        if(key=="body"){
            val body=prefs.getString("body","").orEmpty()
            if(edit.text.toString()!=body){
                edit.setText(body)
                edit.setSelection(body.length)
                state.text="Muse が追記しました"
            }
        }
    }
    store.registerOnSharedPreferenceChangeListener(listener)
    dialog.setOnDismissListener {store.unregisterOnSharedPreferenceChangeListener(listener)}
    dialog.show()
    dialog.window?.apply {
        @Suppress("DEPRECATION")
        decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN
        setBackgroundDrawableResource(android.R.color.transparent)
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setLayout(-1,-1)
    }
    return dialog
}
