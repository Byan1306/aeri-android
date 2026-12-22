// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Streams authorized HTTPS media to a bounded temporary file.
 *  Decoding and CPAL occur off the callback; this cache retains no full track in JVM memory.
 */
internal object ProgressiveCache {
    const val MAX_BYTES = 250L * 1024 * 1024
    private val client = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun key(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }

    suspend fun prepare(context: Context, url: String): File = withContext(Dispatchers.IO) {
        require(VideoLink.direct(url))
        val directory = File(context.cacheDir, "native-progressive").apply { mkdirs() }
        val file = File(directory, key(url) + ".media")
        if (file.exists() && file.length() > 0) return@withContext file
        val temp = File(directory, key(url) + ".partial")
        temp.delete()
        val request = Request.Builder().url(url).header("Accept", "audio/*")
            .header("User-Agent", MusicSearch.USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            require(response.isSuccessful)
            val body = requireNotNull(response.body)
            val length = body.contentLength()
            require(length < 0 || length <= MAX_BYTES)
            temp.outputStream().use { output ->
                body.source().use { source ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        total += read
                        require(total <= MAX_BYTES) { "Progressive media exceeds cache limit" }
                        output.write(buffer, 0, read)
                    }
                    require(total > 0)
                    if (length >= 0) require(total == length)
                }
            }
        }
        require(temp.renameTo(file)) { "Unable to place progressive media" }
        file
    }

    fun clear(context: Context) {
        File(context.cacheDir, "native-progressive").deleteRecursively()
    }
}
