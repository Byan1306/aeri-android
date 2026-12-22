// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.json.JSONObject

data class DesktopTrack(val id:String,val title:String,val artist:String,val duration:Int?,val album:String="",val artwork:String="") {
    val musicUrl:String get()="https://music.youtube.com/watch?v=$id"
}
object DesktopCatalog {
    fun validId(id:String)=NativeCore.validVideoId(id)?:id.matches(Regex("[A-Za-z0-9_-]{11}"))
    fun parse(response:JSONObject):List<DesktopTrack> {
        val tracks=response.getJSONArray("tracks")
        require(tracks.length()<=30){"Invalid desktop catalog response"}
        return List(tracks.length()){i->
            val row=tracks.getJSONObject(i)
            val id=row.optString("id");val title=row.optString("title")
            require(validId(id)&&title.isNotBlank()&&title.length<=512){"Invalid catalog track"}
            DesktopTrack(id,title,row.optString("artist").take(256),row.optInt("duration",-1).takeIf{it in 0..86400},
                row.optString("album").take(256),row.optString("artwork").takeIf(Catalog::https).orEmpty())
        }.distinctBy{it.id}
    }
}
