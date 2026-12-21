package jp.nuits.echomuse.ui

import android.app.AlertDialog
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDateTime
import java.util.Locale
import jp.nuits.echomuse.R
import jp.nuits.echomuse.service.EchoMuseRuntime

internal class NightControl(private val host: MainActivity) {
    private val prefs = host.getSharedPreferences("night", 0)
    private var schedule = NightSchedule(prefs.getInt("start",1380), prefs.getInt("end",420),
        prefs.getBoolean("auto",true))
    private var dialog: AlertDialog? = null

    fun sync(now: LocalDateTime = LocalDateTime.now()) {
        val override = prefs.getLong("period", Long.MIN_VALUE) == schedule.period(now)
        val night = if (!schedule.enabled || override) prefs.getBoolean("manual", false)
            else schedule.isNight(now.hour * 60 + now.minute)
        if (EchoMuseRuntime.state.value.nightDimEnabled != night) EchoMuseRuntime.toggleNightDim()
    }

    fun toggle() {
        val now = LocalDateTime.now()
        prefs.edit().putLong("period",schedule.period(now))
            .putBoolean("manual", !EchoMuseRuntime.state.value.nightDimEnabled).apply()
        sync(now)
    }

    fun dismiss() { dialog?.dismiss() }

    fun edit() {
        if (dialog?.isShowing == true) return
        val face = host.resources.getFont(R.font.biz_udp)
        val auto = Switch(host).apply {
            text = "夜モードを自動で切り替える　"
            typeface = face
            textSize = 18f
            isChecked = schedule.enabled
        }
        val column = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(30,12,30,0)
            addView(auto, -1, 60)
        }
        val row = LinearLayout(host).apply { gravity = Gravity.CENTER }
        fun label(value: String) = TextView(host).apply {
            text = value; typeface = face; textSize = 17f; gravity = Gravity.CENTER
        }
        fun dial(max: Int, initial: Int, desc: String) = NumberPicker(host).apply {
            minValue = 0
            maxValue = max
            value = initial
            setFormatter { String.format(Locale.ROOT,"%02d",it) }
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            contentDescription = desc
            row.addView(this,76,170)
        }
        row.addView(label("開始"),72,60)
        val sh = dial(23,schedule.start/60,"開始時")
        row.addView(label(":"),14,60)
        val sm = dial(59,schedule.start%60,"開始分")
        row.addView(label("終了"),90,60)
        val eh = dial(23,schedule.end/60,"終了時")
        row.addView(label(":"),14,60)
        val em = dial(59,schedule.end%60,"終了分")
        column.addView(row,-1,174)
        column.addView(label("夜は操作がないと5分後に時計だけを表示").apply { textSize=14f },-1,44)
        val d = AlertDialog.Builder(host).setView(column).setPositiveButton("保存",null)
            .setNegativeButton("キャンセル",null).create()
        dialog = d
        d.setOnDismissListener { dialog=null }
        d.show()
        d.window?.setLayout(660,ViewGroup.LayoutParams.WRAP_CONTENT)
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val a=sh.value*60+sm.value
            val b=eh.value*60+em.value
            if (a==b) {
                Toast.makeText(host,"開始と終了を別の時刻にしてください",Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            schedule=NightSchedule(a,b,auto.isChecked)
            prefs.edit().putInt("start",a).putInt("end",b).putBoolean("auto",auto.isChecked)
                .putBoolean("manual",EchoMuseRuntime.state.value.nightDimEnabled).remove("period").apply()
            sync()
            d.dismiss()
        }
    }
}
