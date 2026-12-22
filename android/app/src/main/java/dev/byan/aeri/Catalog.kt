// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Explicitly configured, licensed direct-media catalog; not a YouTube extractor. */
object Catalog {
    private const val MAX_JSON = 2 * 1024 * 1024
    private const val MAX_AUDIO = 250L * 1024 * 1024
    fun https(value: String): Boolean = runCatching {
        val u = URI(value)
        u.scheme == "https" && !u.host.isNullOrBlank() && u.userInfo == null && u.fragment == null
    }.getOrDefault(false)
    fun readLimited(input: InputStream, max: Int = MAX_JSON): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(out.size() + n <= max) { "Document too large" }
            out.write(buffer, 0, n)
        }
        return out.toString("UTF-8")
    }
    internal fun <T> request(url: String, block: (HttpsURLConnection) -> T): T {
        require(https(url)) { "HTTPS URL required" }
        val c = URL(url).openConnection() as HttpsURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 8000
        c.readTimeout = 15000
        try {
            require(c.responseCode == 200) { "Server returned HTTP ${c.responseCode}" }
            return block(c)
        } finally { c.disconnect() }
    }
    fun fetch(url: String): List<Song> = request(url) { c ->
        c.inputStream.use { parse(readLimited(it)) }
    }
    fun parse(json: String): List<Song> {
        val root = JSONObject(json)
        require(root.getInt("version") == 1) { "Unsupported catalog version" }
        val tracks = root.getJSONArray("tracks")
        require(tracks.length() <= 5000) { "Too many tracks" }
        return List(tracks.length()) { i ->
            val t = tracks.getJSONObject(i)
            val uri = t.getString("audioUrl")
            require(VideoLink.direct(uri)) { "Track ${i+1} has an invalid audio URL" }
            val title = t.getString("title").trim()
            require(title.isNotEmpty() && title.length <= 512) { "Invalid track title" }
            val hash = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
            val art = t.optString("artworkUrl").takeIf(::https).orEmpty()
            val lyrics = t.optString("lyrics").take(256000)
            val video = t.optString("videoId").takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }.orEmpty()
            Song("catalog-$hash", title, t.optString("artist").take(512), uri,
                t.optString("album").take(512), lyrics=lyrics, artwork=art,
                downloadable=t.optBoolean("downloadAllowed", false), videoId=video,
                lyricsUrl=t.optString("lyricsUrl").takeIf(::https).orEmpty())
        }.distinctBy { it.id }
    }
    fun lyrics(address:String):String = request(address){c->
        require(c.contentType?.lowercase()?.let{it.startsWith("text/")||it.startsWith("application/octet-stream")}==true) { "Expected a lyrics text file" }
        c.inputStream.use{readLimited(it,256000)}
    }
    fun download(context: Context, song: Song): String {
        require(song.downloadable && https(song.uri)) { "This source does not allow offline downloads" }
        val source=song.downloadUrl.ifBlank{song.uri}
        require(https(source)) { "Invalid download URL" }
        val directory = File(context.filesDir, "offline").apply { mkdirs() }
        val name = MessageDigest.getInstance("SHA-256").digest(song.uri.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 255) }
        val final = File(directory, "$name.audio")
        val temp = File.createTempFile("partial-", ".audio", directory)
        try {
            request(source) { c ->
                require(c.contentType?.substringBefore(';')?.lowercase()?.startsWith("audio/") == true) { "Only direct audio files may be downloaded" }
                require(c.contentLengthLong <= MAX_AUDIO) { "Audio file too large" }
                c.inputStream.use { source -> temp.outputStream().use { output ->
                    var total = 0L; val buffer = ByteArray(65536)
                    while (true) {
                        val n = source.read(buffer); if (n < 0) break
                        total += n; require(total <= MAX_AUDIO) { "Audio file too large" }; output.write(buffer, 0, n)
                    }
                    require(total > 0 && (c.contentLengthLong < 0 || total == c.contentLengthLong)) { "Incomplete audio download" }
                } }
            }
            require(temp.renameTo(final)) { "Unable to save download" }
            return android.net.Uri.fromFile(final).toString()
        } finally { temp.delete() }
    }
    fun delete(context: Context, song: Song) {
        val file = android.net.Uri.parse(song.offlineUri).path?.let(::File) ?: return
        val root = File(context.filesDir, "offline").canonicalFile
        if (file.canonicalFile.parentFile == root) file.delete()
    }
}
