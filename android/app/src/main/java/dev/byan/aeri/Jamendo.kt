// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.json.JSONObject
import java.net.URLEncoder

/** Optional read-only official Jamendo API. Client ID is supplied by the user at runtime. */
object Jamendo {
    private val endpoint="https://api.jamendo.com/v3.0/tracks/"
    fun search(clientId:String,query:String,offset:Int=0):List<Song>{
        require(clientId.matches(Regex("[A-Za-z0-9_-]{4,128}"))){"Enter your Jamendo developer client ID"}
        require(offset in 0..10000)
        val q=URLEncoder.encode(query.take(300),"UTF-8")
        val address="$endpoint?client_id=$clientId&format=json&limit=30&offset=$offset&audioformat=mp32&audiodlformat=mp32&imagesize=300&type=single%20albumtrack&include=lyrics&search=$q"
        return Catalog.request(address){c->c.inputStream.use{parse(Catalog.readLimited(it))}}
    }
    fun parse(json:String):List<Song>{
        val root=JSONObject(json)
        require(root.getJSONObject("headers").optString("status")=="success"){"Jamendo did not accept this request"}
        val results=root.getJSONArray("results")
        require(results.length()<=1000)
        return List(results.length()){i->
            val t=results.getJSONObject(i)
            val id=t.optString("id")
            val uri=t.optString("audio")
            val download=t.optString("audiodownload")
            if(!id.matches(Regex("[0-9]{1,32}"))||!Catalog.https(uri)||t.optString("name").isBlank())null
            else Song("jamendo-$id",t.getString("name"),t.optString("artist_name"),uri,t.optString("album_name"),
                lyrics=t.optString("lyrics").take(256000),
                artwork=t.optString("image").takeIf(Catalog::https).orEmpty(),
                downloadable=t.optBoolean("audiodownload_allowed",false)&&Catalog.https(download),
                downloadUrl=download.takeIf{Catalog.https(it)&&t.optBoolean("audiodownload_allowed",false)}.orEmpty(),
                sourceUrl="https://www.jamendo.com/track/$id",
                licenseUrl=t.optString("license_ccurl").replaceFirst("http://","https://").takeIf(Catalog::https).orEmpty())
        }.filterNotNull().distinctBy{it.id}
    }
}
