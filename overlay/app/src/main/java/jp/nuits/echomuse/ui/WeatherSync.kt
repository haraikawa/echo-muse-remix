package jp.nuits.echomuse.ui

import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

internal fun weatherLabel(code:Int)=when(code){
    0,1 -> "晴れ"
    2,3 -> "曇り"
    45,48 -> "霧"
    in 51..67, in 80..82 -> "雨"
    in 71..77,85,86 -> "雪"
    in 95..99 -> "雷雨"
    else -> "不明"
}

internal class WeatherSync(private val dir:File) {
    private val http=OkHttpClient.Builder().callTimeout(15,TimeUnit.SECONDS).build()
    fun search(query:String):List<JSONObject>{
        val postal=query.replace("-","").replace(" ","")
        if(postal.matches(Regex("[0-9]{7}"))){
            val req=Request.Builder().url("https://geoapi.heartrails.com/api/json?method=searchByPostal&postal=$postal").build()
            return http.newCall(req).execute().use { response ->
                check(response.isSuccessful)
                val rows=JSONObject(response.body!!.string()).getJSONObject("response").optJSONArray("location")
                (0 until (rows?.length()?:0)).map { i ->
                    val row=rows!!.getJSONObject(i)
                    val city=row.getString("city")
                    val shortName=if(city.endsWith("区") && city.contains("市")) city.substringAfter("市") else city
                    JSONObject().put("city",shortName).put("postal",postal)
                        .put("region",row.getString("prefecture")+" "+city+" "+row.optString("town"))
                        .put("lat",row.getDouble("y")).put("lon",row.getDouble("x"))
                }
            }
        }
        val url="https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name",query).addQueryParameter("language","ja")
            .addQueryParameter("countryCode","JP").addQueryParameter("count","10").build()
        return http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            check(response.isSuccessful)
            val rows=JSONObject(response.body!!.string()).optJSONArray("results")
            (0 until (rows?.length()?:0)).map { i ->
                val row=rows!!.getJSONObject(i)
                JSONObject().put("city",row.getString("name")).put("region",row.optString("admin1"))
                    .put("lat",row.getDouble("latitude")).put("lon",row.getDouble("longitude"))
            }
        }
    }
    @Synchronized fun refresh(selected:JSONObject?=null):Boolean {
        val config=File(dir,"desk-city.json")
        if(selected==null && !config.isFile) return false
        val c=selected?:JSONObject(config.readText())
        val lat=c.getDouble("lat")
        val lon=c.getDouble("lon")
        require(lat in -90.0..90.0 && lon in -180.0..180.0)
        val url="https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon"+
            "&current=temperature_2m,weather_code,is_day&timezone=Asia%2FTokyo"
        val current=http.newCall(Request.Builder().url(url).build()).execute().use {
            check(it.isSuccessful)
            JSONObject(it.body!!.string()).getJSONObject("current")
        }
        val stamp=LocalDateTime.parse(current.getString("time"))
        require(kotlin.math.abs(ChronoUnit.MINUTES.between(stamp,LocalDateTime.now()))<=90)
        val result=JSONObject().put("city",c.getString("city")).put("time",stamp.toString())
            .put("temp",current.getDouble("temperature_2m").roundToInt())
            .put("weather",weatherLabel(current.getInt("weather_code")))
            .put("daylight",current.getInt("is_day")==1)
        val tmp=File(dir,"desk-sky.tmp")
        tmp.writeText(result.toString())
        if(selected!=null) {
            val next=File(dir,"desk-city.tmp")
            next.writeText(selected.toString())
            check(next.renameTo(config))
        }
        return tmp.renameTo(File(dir,"desk-sky.json"))
    }
}
