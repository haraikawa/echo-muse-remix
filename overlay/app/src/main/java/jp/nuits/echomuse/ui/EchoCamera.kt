package jp.nuits.echomuse.ui

import android.app.AlertDialog
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import android.widget.Toast
import jp.nuits.echomuse.service.EchoMuseRuntime
import java.io.ByteArrayOutputStream

/** One local trigger per call. No repeating request, gallery, preview stream or disk output. */
internal class EchoCamera(private val host:MainActivity,private val indicator:TextView){
    private val prefs=host.getSharedPreferences("camera-settings",0)
    private val handler=Handler(Looper.getMainLooper())
    private var last=0L
    private var activeShot=0L
    private var run=0
    private var device:CameraDevice?=null
    private var reader:ImageReader?=null
    private var session:CameraCaptureSession?=null
    private var busy=false
    private var pendingConsent=false
    private val allowed get()=host.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED
    private val enabled get()=allowed && prefs.getBoolean("enabled",false)
    private var preview:AlertDialog?=null
    private fun dialog(builder:AlertDialog.Builder):AlertDialog{
        val popup=builder.show()
        for(which in listOf(-1,-2,-3)){
            popup.getButton(which)?.apply {
                setTextColor(Color.WHITE)
                textSize=17f
                minHeight=62
                setBackgroundColor(if(which==-3)0xFF246645.toInt() else 0xFF374151.toInt())
            }
        }
        return popup
    }
    fun settings(){
        dialog(AlertDialog.Builder(host).setTitle("通話中のカメラ　"+if(enabled)"オン" else "オフ")
            .setMessage("通話中に「写真撮りたい」と言うか「撮影」を押すと1枚撮ります。10秒以内に写真について聞くか「写真を送る」を押すと音声サブに送信します。誤認識やMuse側の履歴に注意してください。")
            .setNegativeButton("戻る",null)
            .setNeutralButton("端末で試写・5秒表示"){_,_->indicator.post{consent(false)}}
            .setPositiveButton(if(enabled)"オフにする" else "許可してオン"){_,_->
                if(enabled){prefs.edit().putBoolean("enabled",false).apply();cancel();EchoMuseRuntime.clearSnapshot()}
                else indicator.post{consent(true)}
            })
    }
    private fun consent(enable:Boolean){
        pendingConsent=enable
        if(!allowed)host.requestPermissions(arrayOf(Manifest.permission.CAMERA),3020)
        else grant()
    }
    fun grant(){
        if(!allowed){
            pendingConsent=false
            dialog(AlertDialog.Builder(host).setTitle("カメラの権限がありません")
                .setMessage("「権限」からカメラを許可し、戻ってもう一度試写してください。")
                .setNegativeButton("戻る",null).setPositiveButton("アプリ情報"){_,_->
                    host.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:"+host.packageName)))
                })
            return
        }
        if(pendingConsent){
            prefs.edit().putBoolean("enabled",true).apply()
            Toast.makeText(host,"音声とボタンで撮影できます",Toast.LENGTH_SHORT).show()
        }else {
            indicator.postDelayed({
                if(host.hasWindowFocus() && allowed && !host.isFinishing &&
                    EchoMuseRuntime.state.value.callPhase==jp.nuits.echomuse.service.CallPhase.IDLE)start(0L)
                else Toast.makeText(host,"画面に戻って再度試写してください",Toast.LENGTH_LONG).show()
            },450L)
        }
        pendingConsent=false
    }
    fun trigger(id:Long,at:Long){
        if(id==0L || id==last || busy || !enabled || !host.hasWindowFocus() || !indicator.isAttachedToWindow)return
        if(SystemClock.elapsedRealtime()-at !in 0L..3000L)return
        if(!EchoMuseRuntime.cameraActive(id))return
        start(id)
    }
    fun cancel(){
        val stopped=activeShot
        activeShot=0L
        if(stopped!=0L)EchoMuseRuntime.shotFailed(stopped)
        preview?.dismiss();preview=null
        run++
        busy=false
        runCatching {session?.close()};session=null
        runCatching {device?.close()};device=null
        runCatching {reader?.close()};reader=null
        indicator.visibility=View.GONE
    }
    @android.annotation.SuppressLint("MissingPermission")
    private fun start(id:Long){
        if(!allowed || busy)return
        activeShot=id
        val seq=++run
        busy=true
        indicator.text=if(id==0L)"● 試写中・送信なし" else "● 撮影中　1枚"
        indicator.visibility=View.VISIBLE
        var step="カメラの準備"
        fun fail(){
            if(seq!=run)return
            cancel()
            if(id!=0L)EchoMuseRuntime.shotFailed(id)
            val reason="撮影できませんでした（"+step+"）"
            if(id==0L && host.hasWindowFocus())dialog(AlertDialog.Builder(host).setMessage(reason).setPositiveButton("閉じる",null))
            else Toast.makeText(host,reason,Toast.LENGTH_LONG).show()
        }
        fun visible()=seq==run && indicator.isShown && host.hasWindowFocus() &&
            (id==0L || (enabled && EchoMuseRuntime.cameraActive(id)))
        handler.postDelayed({if(seq==run)fail()},5500)
        indicator.postDelayed({
            if(!visible()){if(seq==run)fail();return@postDelayed}
            // Claim once, after the indicator has been visible.
            if(id!=0L){
                if(!EchoMuseRuntime.claimShot(id)){cancel();return@postDelayed}
                last=id
            }
            try{
                val manager=host.getSystemService(CameraManager::class.java)
                val cam=manager.cameraIdList.first {manager.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING]==CameraCharacteristics.LENS_FACING_FRONT}
                val sizes=manager.getCameraCharacteristics(cam)[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]!!.getOutputSizes(ImageFormat.JPEG)
                val size=sizes.minBy {kotlin.math.abs(it.width-640)}
                val sink=ImageReader.newInstance(size.width,size.height,ImageFormat.JPEG,1)
                reader=sink
                sink.setOnImageAvailableListener({source->
                    if(!visible()){if(seq==run)cancel();return@setOnImageAvailableListener}
                    try{
                        val bytes=source.acquireNextImage()!!.use {image->
                            val buffer=image.planes[0].buffer
                            ByteArray(buffer.remaining()).also {buffer.get(it)}
                        }
                        val bmp=try{BitmapFactory.decodeByteArray(bytes,0,bytes.size,
                            BitmapFactory.Options().apply {inSampleSize=if(size.width>=1200)2 else 1})!!}
                            finally {bytes.fill(0)}
                        if(id==0L){
                            cancel()
                            val photo=android.widget.ImageView(host).apply {
                                setImageBitmap(bmp);adjustViewBounds=true;maxHeight=265
                            }
                            val window=AlertDialog.Builder(host).setTitle("試写成功・送信なし（5秒で破棄）")
                                .setView(photo).setPositiveButton("閉じる",null).create()
                            window.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                            window.setOnDismissListener{photo.setImageDrawable(null);bmp.recycle();if(preview===window)preview=null}
                            preview=window
                            window.show()
                            handler.postDelayed({if(window.isShowing)window.dismiss()},5000)
                            return@setOnImageAvailableListener
                        }
                        val jpeg=ByteArrayOutputStream().use {out->
                            check(bmp.compress(Bitmap.CompressFormat.JPEG,72,out))
                            out.toByteArray()
                        }
                        bmp.recycle()
                        require(jpeg.size in 128..524288)
                        activeShot=0L
                        cancel()
                        EchoMuseRuntime.snapshotTaken(id,jpeg)
                    }catch(_:Exception){fail()}
                },handler)
                step="カメラ起動"
                manager.openCamera(cam,object:CameraDevice.StateCallback(){
                    override fun onDisconnected(c:CameraDevice){c.close();fail()}
                    override fun onError(c:CameraDevice,e:Int){c.close();fail()}
                    override fun onOpened(c:CameraDevice){
                        if(!visible()){c.close();if(seq==run)cancel();return}
                        step="撮影準備"
                        device=c
                        try{
                            @Suppress("DEPRECATION")
                            c.createCaptureSession(listOf(sink.surface),object:CameraCaptureSession.StateCallback(){
                                override fun onConfigureFailed(s:CameraCaptureSession){s.close();fail()}
                                override fun onConfigured(s:CameraCaptureSession){
                                    if(!visible()){s.close();if(seq==run)cancel();return}
                                    step="画像取得"
                                    session=s
                                    try{
                                        val request=c.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                                        request.addTarget(sink.surface)
                                        s.capture(request.build(),null,handler)
                                    }catch(_:Exception){fail()}
                                }
                            },handler)
                        }catch(_:Exception){fail()}
                    }
                },handler)
            }catch(_:Exception){fail()}
        },550)
    }
}
