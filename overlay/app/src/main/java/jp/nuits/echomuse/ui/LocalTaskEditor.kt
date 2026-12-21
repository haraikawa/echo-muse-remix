package jp.nuits.echomuse.ui

import android.app.AlertDialog
import android.text.InputFilter
import android.text.InputType
import android.widget.*

internal fun MainActivity.editLocalTask(
    task:DeskTask?,save:(String,Int,List<Pair<String,String>>)->Unit,delete:()->Unit
){
    val form=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL;setPadding(24,8,24,8)}
    fun field(prompt:String,value:String)=EditText(this).apply {
        hint=prompt;setSingleLine();filters=arrayOf(InputFilter.LengthFilter(160));setText(value)
        form.addView(this,-1,65)
    }
    val title=field("タスク名",task?.title.orEmpty())
    val minutes=field("見積（分・省略可）",task?.minutes?.takeIf {it>0}?.toString().orEmpty())
    minutes.inputType=InputType.TYPE_CLASS_NUMBER
    val subs=mutableListOf<Pair<String,EditText>>()
    fun add(sub:DeskSubtask?){
        subs.add(sub?.id.orEmpty() to field("サブタスク",sub?.title.orEmpty()))
    }
    task?.subtasks?.forEach {add(it)}
    add(null)
    val scroll=ScrollView(this).apply {addView(form)}
    val dialog=AlertDialog.Builder(this).setTitle(if(task==null)"端末に追加" else "端末のタスクを編集")
        .setView(scroll).setNegativeButton("キャンセル",null).setPositiveButton("保存",null)
        .setNeutralButton("＋ サブタスク",null).show()
    dialog.window?.setLayout(770,440)
    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
        add(null)
        subs.last().second.requestFocus()
        scroll.post {scroll.fullScroll(android.view.View.FOCUS_DOWN)}
    }
    if(task!=null)form.addView(Button(this).apply{
        text="このタスクを削除"
        setOnClickListener {
            AlertDialog.Builder(this@editLocalTask).setMessage("サブタスクも含めて削除しますか？")
                .setNegativeButton("戻る",null).setPositiveButton("削除"){_,_->delete();dialog.dismiss()}.show()
        }
    })
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        val name=title.text.toString().trim()
        val estimate=minutes.text.toString().ifBlank {"0"}.toIntOrNull()
        if(name.isEmpty()){title.error="名前を入力してください";return@setOnClickListener}
        if(estimate==null || estimate !in 0..1440){minutes.error="0〜1440分で入力してください";return@setOnClickListener}
        val children=subs.map {(id,field)->id to field.text.toString().trim()}
        fun submit(){save(name,estimate,children.filter {it.second.isNotEmpty()});dialog.dismiss()}
        if(children.any {it.first.isNotEmpty() && it.second.isEmpty()}){
            AlertDialog.Builder(this).setMessage("空欄にしたサブタスクを削除しますか？")
                .setNegativeButton("戻る",null).setPositiveButton("削除して保存"){_,_->submit()}.show()
        }else submit()
    }
}
