// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.resume

/** Android DTO and transport boundary for Aeri's original Rust catalog.
 * A catalog response is metadata, never an authorization to stream its audio. */
internal object MusicSearch {
    const val USER_AGENT = "AeriAndroid/0.1 (https://github.com/Byan1306/aeri-android)"
    enum class Category(val wire:String,val label:String) {
        SONGS("songs","Songs"), TOP("top","Top result"), VIDEOS("videos","Videos"),
        ARTISTS("artists","Artists"), ALBUMS("albums","Albums"), PLAYLISTS("playlists","Playlists"),
        COMMUNITY("community","Community playlists"), PODCASTS("podcasts","Podcasts"), EPISODES("episodes","Episodes")
    }
    data class Link(val name:String,val id:String?)
    data class Thumb(val url:String,val width:Int,val height:Int)
    data class Track(val id:String,val title:String,val artists:List<Link>,val album:Link?,
                     val duration:Int?,val thumbs:List<Thumb>,val video:Boolean,val musicVideo:Boolean,
                     val explicit:Boolean,val plays:Long?,val trackNr:Int?,val standsFor:String?) {
        val artist get()=artists.joinToString(", "){it.name}
        val artwork get()=art(thumbs)
        /** No title-based or fuzzy catalog substitution. Explicit ID association only. */
        fun authorized(songs:List<Song>):Song? = VideoLink(id).authorized(songs)
    }
    data class Card(val title:String,val subtitle:String,val thumbs:List<Thumb>,val type:String,
                    val id:String,val track:Track?,val links:List<Link>,val albumId:String?,val round:Boolean) {
        val artwork get()=art(thumbs)
    }
    data class Page(val query:String,val category:Category,val tracks:List<Track>,
                    val cards:List<Card>,val top:Card?,val spelling:Pair<String,String>?,val next:String?) {
        fun playableQueue(library:List<Song>):List<Song> =
            (listOfNotNull(top?.track)+tracks).mapNotNull{it.authorized(library)}.distinctBy{it.id}
    }

    class NotAuthorized : IllegalStateException("YouTube Music catalog access is not authorized in this build.")
    class HttpError(val status: Int, val retryAfter: String? = null) : IOException()
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()

    // No default endpoint: InnerTube is not a documented public search API.
    // Only a publisher-configured service expressly authorized to provide the
    // original catalog response may supply it. Never fall back to another catalog.
    fun request(endpoint:String, category:Category, body:JSONObject):Request {
        if(endpoint.isBlank()) throw NotAuthorized()
        require(SourceHttp.allowed(endpoint)){"Invalid authorized catalog endpoint"}
        val url=java.net.URI(endpoint)
        require(url.rawQuery==null && url.fragment==null && url.port in listOf(-1,443))
        val host=url.host.lowercase(java.util.Locale.ROOT).trimEnd('.')
        require(listOf("youtube.com","youtu.be","googlevideo.com","googleapis.com").none{
            host==it || host.endsWith("."+it)
        }) {
            "Private provider endpoints are not supported"
        }
        val envelope=JSONObject().put("category",category.wire).put("request",body)
        return Request.Builder().url(endpoint)
            .header("Accept","application/json").header("User-Agent",USER_AGENT)
            .post(envelope.toString().toRequestBody("application/json".toMediaType())).build()
    }

    internal suspend fun fetch(request: Request, transport: OkHttpClient = client): ByteArray = suspendCancellableCoroutine { continuation ->
        val call = transport.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                val data = try {
                    response.use {
                        if (!it.isSuccessful) throw HttpError(it.code, it.header("Retry-After"))
                        val source = requireNotNull(it.body).source()
                        require(!source.request(2097153L))
                        source.readByteArray()
                    }
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                    return
                }
                continuation.resume(data)
            }
        })
    }

    private fun core(op:String,category:Category, data:JSONObject):JSONObject =
        NativeCore.page(NativeCore.Format.AERI,data.put("op",op).put("category",category.wire).toString().toByteArray())

    fun plan(query:String,category:Category,cursor:String?):JSONObject =
        core("plan",category,JSONObject().put("query",query).put("continuation",cursor))

    private fun JSONObject.stringOrNull(key:String):String? =
        if(isNull(key)) null else optString(key).takeIf{it.isNotEmpty()}
    private fun JSONObject.objects(key:String):List<JSONObject> =
        getJSONArray(key).let{array-> List(array.length()){array.getJSONObject(it)}}
    private fun link(row:JSONObject)=Link(row.getString("name"),row.stringOrNull("id"))
    private fun thumbs(row:JSONObject)=row.objects("thumbs").map{
        Thumb(it.getString("url"),it.getInt("width"),it.getInt("height"))
    }
    private fun art(thumbs:List<Thumb>):String =
        thumbs.filter { thumb ->
            runCatching {
                val u=java.net.URI(thumb.url)
                val h=u.host ?: return@runCatching false
                u.scheme=="https" && u.userInfo==null && u.port in listOf(-1,443) &&
                    listOf("googleusercontent.com","ggpht.com","ytimg.com").any{h==it||h.endsWith("."+it)}
            }.getOrDefault(false)
        }.minByOrNull { if(it.width>=120) it.width else Int.MAX_VALUE-it.width }?.url.orEmpty()
    private fun track(row:JSONObject):Track {
        require(DesktopCatalog.validId(row.getString("id")))
        return Track(row.getString("id"),row.getString("title"),row.objects("artists").map(::link),
            row.optJSONObject("album")?.let(::link), row.optInt("duration",-1).takeIf{it>=0},
            thumbs(row),row.optBoolean("video"),row.optBoolean("music_video"),row.optBoolean("explicit"),
            row.optLong("plays",-1).takeIf{it>=0},row.optInt("track_nr",-1).takeIf{it>=0},row.stringOrNull("stands_for"))
    }
    private fun card(row:JSONObject):Card {
        val target=row.getJSONObject("target")
        val type=target.keys().asSequence().single()
        val song=if(type=="Song")track(target.getJSONObject(type)) else null
        return Card(row.getString("title"),row.getString("subtitle"),thumbs(row),type,
            song?.id?:target.getString(type),song,row.objects("links").map(::link),row.stringOrNull("album"),row.getBoolean("round"))
    }
    fun decode(query:String,category:Category,bytes:ByteArray):Page {
        require(bytes.size in 1..2097152)
        val data=core("parse",category,JSONObject().put("response",JSONObject(bytes.toString(Charsets.UTF_8))))
        check(data.getString("category")==category.wire)
        return Page(query,category,data.objects("tracks").map(::track),data.objects("cards").map(::card),
            data.optJSONObject("top")?.let(::card),data.optJSONObject("spelling")?.let{it.getString("kind") to it.getString("query")},
            data.stringOrNull("continuation")?.takeIf{it.length<=4096})
    }

    suspend fun search(query:String,category:Category,cursor:String?,endpoint:String):Page {
        if(endpoint.isBlank()) throw NotAuthorized()
        return search(query,category,cursor){body ->
            val transport=SourceHttp.client.newBuilder().callTimeout(20,TimeUnit.SECONDS).build()
            retryMusicRequest { fetch(request(endpoint,category,body),transport) }
        }
    }

    /** Injectable for parser contract tests, never populated with fake data in the app. */
    internal suspend fun search(query:String,category:Category,cursor:String?,transport:suspend (JSONObject)->ByteArray):Page {
        val body=withContext(Dispatchers.Default){plan(query,category,cursor)}
        val bytes=transport(body)
        return withContext(Dispatchers.Default){
            val page=decode(query,category,bytes)
            page.copy(next=page.next?.takeUnless{it==cursor})
        }
    }
}
