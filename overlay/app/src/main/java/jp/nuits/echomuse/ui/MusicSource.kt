package jp.nuits.echomuse.ui

import android.media.MediaDataSource
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

internal data class Song(val id:String,val title:String,val artist:String,val album:String,
                         val seconds:Int,val folder:String,val format:String){
    val detail get()=listOf(artist,album).filter {it.isNotBlank()}.joinToString("  /  ").ifBlank {folder}
}
internal fun parseSongs(raw:String):List<Song>{
    val list=JSONArray(raw)
    return (0 until list.length()).map { n->
        val row=list.getJSONArray(n)
        Song(row.getString(0).also {require(it.matches(Regex("[a-f0-9]{24}")))},
            row.getString(1),row.getString(2),row.getString(3),row.getInt(4),row.getString(5),row.getString(6))
    }
}

internal class MusicSource(dir:File){
    private val cfg=JSONObject(File(dir,"music-access.json").readText())
    private val musicHost=cfg.getString("host").also {require(it.matches(Regex("[a-zA-Z0-9.-]+")))}
    private val client:OkHttpClient
    init {
        val cert=CertificateFactory.getInstance("X.509").generateCertificate(cfg.getString("cert").byteInputStream())
        val keys=KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null,null)
            setCertificateEntry("home",cert)
        }
        val factory=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {init(keys)}
        val trust=factory.trustManagers.filterIsInstance<X509TrustManager>().single()
        val tls=SSLContext.getInstance("TLS").apply {init(null,arrayOf(trust),null)}
        client=OkHttpClient.Builder().sslSocketFactory(tls.socketFactory,trust)
            .connectTimeout(5,TimeUnit.SECONDS).readTimeout(40,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
    }
    private fun get(path:String,range:String?=null,head:Boolean=false)=client.newCall(
        Request.Builder().url("https://$musicHost:18443/$path")
            .header("Authorization","Bearer "+cfg.getString("key"))
            .header("Accept-Encoding","identity")
            .apply {if(range!=null)header("Range",range);if(head)head()}.build()
    ).execute()
    fun library()=get("library").use {
        if(!it.isSuccessful) throw IOException("HTTP "+it.code)
        parseSongs(it.body!!.string())
    }
    fun art(id:String)=get("art/$id").use {if(it.isSuccessful)it.body?.bytes() else null}
    fun stream(id:String):MediaDataSource{
        val path="audio/$id"
        val length=get(path,head=true).use {
            if(!it.isSuccessful) throw IOException()
            it.header("Content-Length")!!.toLong()
        }
        return object:MediaDataSource(){
            private var offset=-1L
            private var chunk=ByteArray(0)
            @Volatile private var closed=false
            override fun getSize()=length
            override fun close(){closed=true}
            @Synchronized override fun readAt(position:Long,buffer:ByteArray,start:Int,size:Int):Int{
                if(size==0)return 0
                if(closed || position<0 || position>=length)return -1
                if(position<offset || position>=offset+chunk.size){
                    val end=minOf(position+524287,length-1)
                    val bytes=get(path,"bytes=$position-$end").use {
                        if(it.code!=206 || it.header("Content-Range")!="bytes $position-$end/$length")throw IOException()
                        it.body!!.bytes()
                    }
                    if(bytes.size.toLong()!=end-position+1)throw IOException()
                    chunk=bytes
                    offset=position
                }
                val at=(position-offset).toInt()
                val count=minOf(size,chunk.size-at)
                chunk.copyInto(buffer,start,at,at+count)
                return count
            }
        }
    }
}
