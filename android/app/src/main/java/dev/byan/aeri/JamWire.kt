// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Locale

/** Wire-compatible subset of the upstream Aeri Jam v1 protocol. */
object JamWire {
    private const val ALPHABET="ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    fun normalize(code:String):String? {
        val cleaned=code.filterNot{it.isWhitespace()||it=='-'}.uppercase(Locale.ROOT)
        val key=if(cleaned.length==8&&cleaned.startsWith("JM"))cleaned.drop(2)else cleaned
        return key.takeIf{NativeCore.validCode(it)?: (it.length==6&&it.all{c->c in ALPHABET})}
    }
    fun newCode():String{
        val random=SecureRandom()
        return (1..6).map{ALPHABET[random.nextInt(ALPHABET.length)]}.joinToString("")
    }
    fun track(song:Song):JSONObject{
        require(DesktopCatalog.validId(song.videoId))
        return JSONObject().put("id",song.videoId).put("title",song.title.take(256))
            .put("artists",JSONArray().put(JSONObject().put("name",song.artist.take(256)).put("id",JSONObject.NULL)))
            .put("album",if(song.album.isBlank())JSONObject.NULL else JSONObject().put("name",song.album.take(256)).put("id",JSONObject.NULL))
            .put("duration",JSONObject.NULL).put("thumbs",JSONArray()).put("track_nr",JSONObject.NULL).put("plays",JSONObject.NULL)
    }
    fun queue(value:JSONObject):List<DesktopTrack>{
        val array=value.getJSONArray("queue")
        require(array.length()<=200)
        return List(array.length()){i->
            val t=array.getJSONObject(i)
            val id=t.getString("id");require(DesktopCatalog.validId(id))
            val artists=t.optJSONArray("artists")
            val names=if(artists==null)"" else List(minOf(artists.length(),20)){artists.optJSONObject(it)?.optString("name").orEmpty()}.joinToString(", ")
            DesktopTrack(id,t.optString("title").take(256),names.take(256),t.optInt("duration",-1).takeIf{it in 0..86400})
        }
    }
    fun tick(value:JSONObject,offset:Long,now:Long=System.currentTimeMillis(),elapsed:Long=android.os.SystemClock.elapsedRealtime()):JamTick{
        val id=value.getString("vid")
        require(id.isEmpty()||DesktopCatalog.validId(id))
        val position=value.getLong("pos");require(position in 0..86_400_000)
        val playing=value.getBoolean("playing")
        val age=(now+offset-value.optLong("ts",now+offset)).coerceIn(0,60000L)
        return JamTick(id,(position+if(playing)age else 0).coerceAtMost(86_400_000),playing,elapsed)
    }
}
data class JamTick(val id:String,val position:Long,val playing:Boolean,val received:Long){
    fun target(now:Long=android.os.SystemClock.elapsedRealtime())=
        (position+if(playing)(now-received).coerceIn(0,60000L)else 0).coerceAtMost(86_400_000)
}
data class JamRoom(val connected:Boolean=false,val you:String="",val host:String="",val members:List<String> = emptyList(),
                   val control:Boolean=false,val allowQueue:Boolean=false,val tracks:List<DesktopTrack> = emptyList(),
                   val tick:JamTick?=null,val status:String="Connecting…"){
    val isHost:Boolean get()=you.isNotEmpty()&&you==host
}
