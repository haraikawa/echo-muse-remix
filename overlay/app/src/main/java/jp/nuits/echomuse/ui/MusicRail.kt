package jp.nuits.echomuse.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

internal class MusicRail(context:Context, letters:List<Char>,font:Typeface,
    private val paper:Int,private val ink:Int,private val accent:Int,
    private val jump:(Int)->Unit):View(context){
    private val starts=linkedMapOf<Char,Int>().apply {
        letters.forEachIndexed {i,c->if(c !in this)put(c,i)}
    }
    private val keys=starts.keys.toList()
    private val brush=Paint(Paint.ANTI_ALIAS_FLAG).apply {typeface=font;textAlign=Paint.Align.CENTER}
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private var down=0f
    private var downX=0f
    private var center=-1f
    private var rejected=false
    private var selected=-1
    private var active=false
    private val fade=Runnable {animate().alpha(0f).setDuration(175).start()}
    init {alpha=0f;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO}
    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{
                if(e.x>=24 || keys.isEmpty())return false
                down=e.y;downX=e.x;rejected=false
                active=false
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE->{
                if(!active){
                    if(abs(e.x-downX)>slop && abs(e.x-downX)>abs(e.y-down))rejected=true
                    if(rejected || abs(e.y-down)<slop)return true
                    active=true
                    selected=-1
                    removeCallbacks(fade)
                    animate().cancel()
                    animate().alpha(1f).setDuration(145).start()
                }
                center=musicRailPosition(e.y,height,keys.size)
                val n=(center+.5f).toInt()
                invalidate()
                if(n!=selected){
                    selected=n
                    jump(starts.getValue(keys[n]))
                }
            }
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_UP->{
                if(active)postDelayed(fade,120)
                active=false
                parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
    override fun onDetachedFromWindow(){
        removeCallbacks(fade)
        animate().cancel()
        super.onDetachedFromWindow()
    }
    override fun onDraw(canvas:Canvas){
        if(selected<0)return
        val step=(height-44f)/keys.size
        brush.color=paper;brush.alpha=239
        canvas.drawRoundRect(2f,8f,46f,height-8f,22f,22f,brush)
        keys.forEachIndexed {i,c->
            val distance=abs(i-center)
            val weight=(1f-distance/2.6f).coerceAtLeast(0f)
            val x=if(i==selected)98f+8f*weight else 24f+54f*weight*weight
            val y=22+(i+.5f)*step
            if(i==selected){
                brush.color=accent
                canvas.drawCircle(x,y,27f,brush)
            }
            brush.color=when {i==selected->paper;distance<1.5f->accent;else->ink}
            brush.textSize=if(i==selected)30f else minOf(16f,step-1)+6f*weight
            canvas.drawText(c.toString(),x,y-(brush.ascent()+brush.descent())/2,brush)
        }
    }
}
