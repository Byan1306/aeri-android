// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.resume

internal object MusicSearch {
    const val USER_AGENT = "AeriAndroid/0.1 (https://github.com/Byan1306/aeri-android)"
    data class Page(val query: String, val youtube: Boolean,
                    val audio: List<Song> = emptyList(), val videos: List<DesktopTrack> = emptyList(),
                    val next: String? = null)
    class ProviderBusy : IOException()
    class HttpError(val status: Int, val retryAfter: String? = null) : IOException()
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()

    internal fun request(query: String, key: String?, cursor: String?, locale: Locale): Request {
        require(query.isNotBlank() && query.length <= 200)
        val request = Request.Builder().header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
        val url = if (key == null) {
            // CirrusSearch frequently returns an explicit overload error. Openverse
            // provides discovery only: recheck every candidate with Commons itself.
            "https://api.openverse.org/v1/audio/".toHttpUrl().newBuilder().apply {
                addQueryParameter("q",query)
                addQueryParameter("source","wikimedia_audio")
                addQueryParameter("license","cc0,pdm")
                addQueryParameter("page_size","12")
                val page=cursor?.toIntOrNull() ?: 1
                require(page in 1..20)
                addQueryParameter("page",page.toString())
            }
        } else {
            require(key.matches(Regex("[A-Za-z0-9_-]{10,128}")))
            request.header("X-Goog-Api-Key",key)
            "https://youtube.googleapis.com/youtube/v3/search".toHttpUrl().newBuilder().apply {
                addQueryParameter("part","snippet")
                addQueryParameter("type","video")
                addQueryParameter("videoCategoryId","10")
                addQueryParameter("videoEmbeddable","true")
                addQueryParameter("videoSyndicated","true")
                addQueryParameter("maxResults","20")
                addQueryParameter("q",query)
                if (locale.country.length == 2) addQueryParameter("regionCode",locale.country)
                if (locale.language.length == 2) addQueryParameter("relevanceLanguage",locale.language)
                if (cursor != null) addQueryParameter("pageToken",cursor)
            }
        }
        return request.url(url.build()).build()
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
                        // Bound the decompressed response, including chunked transfers.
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

    private fun plain(value: String) = Html.fromHtml(value, Html.FROM_HTML_MODE_COMPACT)
        .toString().trim().take(512)

    internal fun decode(query: String, youtube: Boolean, bytes: ByteArray): Page {
        val format = if (youtube) NativeCore.Format.YOUTUBE else NativeCore.Format.COMMONS
        val page = NativeCore.page(format, bytes)
        if (page.optBoolean("busy")) throw ProviderBusy()
        val tracks = page.getJSONArray("tracks")
        fun token(name: String) = if (page.isNull(name)) null else
            page.optString(name).takeIf { it.length in 1..1024 }
        if (youtube) {
            val results = DesktopCatalog.parse(page).map { it.copy(title=plain(it.title),artist=plain(it.artist)) }
            return Page(query,true,videos=results,next=token("continuation"))
        }
        val results = List(tracks.length()) { i ->
            val row = tracks.getJSONObject(i)
            Song(row.getString("id"),row.getString("title"),
                plain(row.getString("artist")).ifBlank { "Wikimedia Commons" },
                row.getString("uri"),sourceUrl=row.getString("source"),licenseUrl=row.getString("license"))
        }.distinctBy { it.id }
        return Page(query,false,audio=results,next=token("offset")?.takeIf { it.toIntOrNull() in 1..10000 })
    }

    internal data class Discovery(val ids: List<String>, val next: String?)

    internal fun discover(bytes: ByteArray, expectedPage: Int): Discovery {
        val root = JSONObject(bytes.toString(Charsets.UTF_8))
        require(root.getInt("page") == expectedPage)
        val rows = root.getJSONArray("results")
        require(rows.length() <= 12)
        val ids = List(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            // Never use an index's stale media URL directly. Only trust a Commons
            // page ID, then resolve the live license and audio URL in the Rust core.
            val link = row.optString("foreign_landing_url").toHttpUrlOrNull()
            if (row.optString("source") != "wikimedia_audio" ||
                row.optString("license") !in setOf("cc0", "pdm") ||
                row.optString("filetype").lowercase(Locale.ROOT) !in setOf("mp3","ogg","oga","flac","wav") ||
                link == null || !link.isHttps || link.host != "commons.wikimedia.org" ||
                link.encodedPath != "/w/index.php" || link.port != 443 ||
                link.username.isNotEmpty() || link.password.isNotEmpty()) null
            else link.queryParameter("curid")?.takeIf { it.matches(Regex("[1-9][0-9]{0,11}")) }
        }.filterNotNull().distinct()
        val next = (expectedPage + 1).takeIf { it <= minOf(root.getInt("page_count"),20) }?.toString()
        return Discovery(ids,next)
    }

    internal fun verifyRequest(ids: List<String>): Request {
        require(ids.size in 1..12 && ids.all { it.matches(Regex("[1-9][0-9]{0,11}")) })
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action","query").addQueryParameter("format","json")
            .addQueryParameter("formatversion","2").addQueryParameter("pageids",ids.joinToString("|"))
            .addQueryParameter("prop","imageinfo").addQueryParameter("iiprop","url|mime|extmetadata")
            .addQueryParameter("iiextmetadatafilter","LicenseShortName|Artist|Copyrighted").build()
        return Request.Builder().url(url).header("Accept","application/json").header("User-Agent",USER_AGENT).build()
    }

    suspend fun search(query: String, key: String?, cursor: String?): Page {
        val request = request(query,key,cursor,Locale.getDefault())
        val bytes = retryMusicRequest { fetch(request) }
        if (key != null) return withContext(Dispatchers.Default) {
            val page = decode(query,true,bytes)
            page.copy(next=page.next?.takeUnless { it == cursor })
        }
        val candidates = withContext(Dispatchers.Default) { discover(bytes,cursor?.toInt() ?: 1) }
        if (candidates.ids.isEmpty()) return Page(query,false,next=candidates.next)
        val verified = retryMusicRequest {
            val metadata = fetch(verifyRequest(candidates.ids))
            withContext(Dispatchers.Default) { decode(query,false,metadata) }
        }
        val byId = verified.audio.associateBy { it.id }
        return verified.copy(audio=candidates.ids.mapNotNull { byId["commons-$it"] },next=candidates.next)
    }
}
