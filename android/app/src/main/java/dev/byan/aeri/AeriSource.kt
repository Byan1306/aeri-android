// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Aeri PC add-ons. Only Rust understands provider JSON, matching and query construction. */
internal class AeriSource(
    private val fetch: suspend (String) -> JSONObject = SourceHttp::json,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 }
) {
    class Hit(val title: String, val artist: String, internal val row: JSONObject)

    suspend fun search(base: String, title: String, artist: String = "", duration: Int? = null): List<Hit> =
        withContext(Dispatchers.IO) {
            require(title.isNotBlank() && title.length <= 256 && artist.length <= 256 && base.length <= 4096)
            val args = JSONObject().put("base", base)
            val manifest = fetch(core("manifest", args).getString("url"))
            args.put("manifest", manifest).put("title", title).put("artist", artist).put("duration", duration)
            val plan = core("search", args)
            suspend fun query(url: String): List<Hit> {
                val result = core("tracks", args.put("response", fetch(url))).getJSONArray("tracks")
                return List(result.length()) {
                    val row = result.getJSONObject(it)
                    Hit(row.getString("title"), row.getString("artist"), row)
                }
            }
            val first = plan.getString("url")
            val fallback = plan.getString("fallback")
            query(first).ifEmpty { if (first == fallback) emptyList() else query(fallback) }
        }

    private suspend fun stream(hit: Hit): JSONObject = hit.row.optJSONObject("media")
        ?: core("media", JSONObject().put("response", fetch(hit.row.getString("endpoint"))))

    suspend fun prepare(hit: Hit): Ticket = withContext(Dispatchers.IO) { Ticket(hit, stream(hit)) }

    // Only the opaque item ID crosses MediaSession. A seek may reopen the stream
    // after a signed URL has expired. Renew on Media3's loader thread, never on UI.
    inner class Ticket(private val hit: Hit, private var media: JSONObject) {
        private val dash = media.getBoolean("dash")
        private val id = "source-" + UUID.randomUUID()
        val song = Song(id, hit.title, hit.artist, "aerisource://track/" + id + if (dash) ".mpd" else "")
        private fun stale() = media.optLong("expires", Long.MAX_VALUE) <= clock() + 5

        @Synchronized
        fun resolve(): String {
            try {
                if (stale() && hit.row.has("endpoint")) {
                    val fresh = runBlocking { stream(hit) }
                    check(fresh.getBoolean("dash") == dash)
                    media = fresh
                }
                check(!stale())
                return media.getString("url")
            } catch (_: Exception) {
                throw IOException("Source unavailable")
            }
        }
    }

    companion object {
        internal fun core(op: String, data: JSONObject): JSONObject = NativeCore.page(
            NativeCore.Format.SOURCE, data.put("op", op).toString().toByteArray()
        )
    }
}

/** No implicit proxy DNS, cookies, cross-host redirects or local-network access. */
internal object SourceHttp {
    fun allowed(url: String): Boolean = runCatching {
        AeriSource.core("request", JSONObject().put("url", url)).getBoolean("allowed")
    }.getOrDefault(false)

    val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .followRedirects(false).followSslRedirects(false)
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                return Dns.SYSTEM.lookup(hostname).filter {
                    runCatching {
                        AeriSource.core("address", JSONObject().put("ip", it.hostAddress)).getBoolean("allowed")
                    }.getOrDefault(false)
                }.ifEmpty { throw UnknownHostException("Source address refused") }
            }
        })
        .addInterceptor { chain ->
            if (!allowed(chain.request().url.toString())) throw IOException("Source URL refused")
            chain.proceed(chain.request())
        }.build()
    private val metadata = client.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()

    suspend fun json(url: String): JSONObject {
        var attempt = 1
        while (true) {
            val request = Request.Builder().url(url).header("Accept", "application/json")
                .header("User-Agent", MusicSearch.USER_AGENT).build()
            try {
                val bytes = MusicSearch.fetch(request, metadata)
                return JSONObject(bytes.toString(Charsets.UTF_8))
            } catch (error: MusicSearch.HttpError) {
                val delay = retryDelay(attempt, error.status, null)
                    ?: throw error
                kotlinx.coroutines.delay(delay)
            } catch (error: IOException) {
                val delay = retryDelay(attempt, null, null)
                    ?: throw error
                kotlinx.coroutines.delay(delay)
            }
            attempt++
        }
    }
}
