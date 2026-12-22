// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import java.net.URI
import org.json.JSONObject

internal data class VideoLink(val id:String, val seconds:Int=0) {
    init { require(DesktopCatalog.validId(id) && seconds in 0..86400) }
    val embeddedUrl get() = "https://www.youtube.com/embed/$id?playsinline=1&autoplay=0&start=$seconds"

    // Only an explicit video ID association is strong enough for automatic matching.
    fun authorized(songs:List<Song>):Song? = songs.asSequence().filter {
        it.videoId==id && (it.uri.startsWith("content://") || direct(it.uri))
    }.minByOrNull { if(it.offlineUri.isNotBlank() || it.uri.startsWith("content://")) 0 else 1 }

    companion object {
        fun direct(uri:String):Boolean {
            if(!Catalog.https(uri))return false
            val host=URI(uri).host.lowercase().trimEnd('.')
            return listOf("youtube.com","youtu.be","youtube-nocookie.com","googlevideo.com")
                .none { host==it || host.endsWith(".$it") }
        }
        fun parse(input:String):VideoLink? {
            if(input.length !in 1..4096 || !NativeCore.loaded)return null
            return runCatching {
                val result=NativeCore.page(NativeCore.Format.LINK,JSONObject().put("link",input).toString().toByteArray())
                VideoLink(result.getString("id"),result.getInt("start"))
            }.getOrNull()
        }
    }
}
