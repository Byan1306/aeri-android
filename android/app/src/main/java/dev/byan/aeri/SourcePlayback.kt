// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.io.IOException

/** Only opaque IDs and metadata are sent to the media session. A new
 * selection discards obsolete tickets. Never persist endpoint credentials. */
internal object SourcePlayback {
    private const val LIMIT = 50
    @Volatile private var tickets = emptyMap<String, AeriSource.Ticket>()
    @Volatile private var recordings = emptyMap<String, Song>()

    @Synchronized fun enqueue(ticket: AeriSource.Ticket, keep: Set<String> = emptySet()): Boolean {
        val retained = tickets.filterKeys { it in keep }
        val retainedRecordings = recordings.filterKeys { it in keep }
        if (retained.size + retainedRecordings.size >= LIMIT) return false
        tickets = retained + (ticket.song.id to ticket)
        recordings = retainedRecordings
        return true
    }
    /** A real, license-filtered search result is a session-only queue, not a library import. */
    @Synchronized fun setRecordings(songs: List<Song>): Boolean {
        if (songs.isEmpty() || songs.size > LIMIT || songs.any {
            !it.id.matches(Regex("commons-[1-9][0-9]*")) || !recordingUrl(it.uri) || it.offlineUri.isNotBlank() ||
                it.licenseUrl !in setOf("https://creativecommons.org/publicdomain/zero/1.0/",
                    "https://creativecommons.org/publicdomain/mark/1.0/")
        }) return false
        tickets = emptyMap()
        recordings = songs.associateBy { it.id }
        return true
    }
    private fun recordingUrl(url:String):Boolean = runCatching {
        val parsed=java.net.URI(url)
        parsed.scheme=="https" && parsed.host=="upload.wikimedia.org" && parsed.port==-1 &&
            parsed.userInfo==null && parsed.fragment==null && parsed.rawQuery==null &&
            parsed.path.startsWith("/wikipedia/commons/")
    }.getOrDefault(false)
    @Synchronized fun clear() { tickets = emptyMap(); recordings = emptyMap() }
    fun ticket(id: String) = tickets[id]
    fun recording(id:String) = recordings[id]
    fun song(id: String?) = id?.let { tickets[it]?.song ?: recordings[it] }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class AeriMediaSources(
    context: Context,
    private val upstream: DataSource.Factory = OkHttpDataSource.Factory(SourceHttp.client).setUserAgent(MusicSearch.USER_AGENT),
    private val regular: MediaSource.Factory = DefaultMediaSourceFactory(context).setLoadErrorHandlingPolicy(MusicLoadPolicy())
) : MediaSource.Factory by regular {
    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        // Search results were already verified by Commons's current file metadata.
        // Keep them on the guarded HTTPS/OkHttp route with the identifying UA,
        // even though their MediaItem contains a normal direct HTTPS URI.
        val recording = SourcePlayback.recording(mediaItem.mediaId)
        if(recording!=null && uri?.toString()==recording.uri) {
            val guarded=ResolvingDataSource.Factory(upstream) { request ->
                if(request.uri!=uri || !SourceHttp.allowed(request.uri.toString())) throw IOException("Recording URL refused")
                request
            }
            return DefaultMediaSourceFactory(guarded).setLoadErrorHandlingPolicy(MusicLoadPolicy()).createMediaSource(mediaItem)
        }
        if (uri?.scheme != "aerisource") return regular.createMediaSource(mediaItem)
        val ticket = SourcePlayback.ticket(mediaItem.mediaId)?.takeIf {
            it.song.id == mediaItem.mediaId && it.song.uri == uri.toString()
        }
        val loader = ResolvingDataSource.Factory(upstream) { request ->
            val url = if (request.uri == uri) ticket?.resolve() else request.uri.toString()
            // Also check all DASH subrequests. The upstream only speaks HTTPS.
            if (url == null || !SourceHttp.allowed(url)) throw IOException("Source unavailable")
            request.withUri(Uri.parse(url))
        }
        return DefaultMediaSourceFactory(loader).setLoadErrorHandlingPolicy(MusicLoadPolicy()).createMediaSource(mediaItem)
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private class MusicLoadPolicy : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(4) {
    override fun getRetryDelayMsFor(info: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val stop = androidx.media3.common.C.TIME_UNSET
        if (super.getRetryDelayMsFor(info) == stop) return stop
        val error = info.exception
        val response = error as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
        if (response == null && error !is androidx.media3.datasource.HttpDataSource.HttpDataSourceException) {
            return super.getRetryDelayMsFor(info)
        }
        val after = response?.headerFields?.entries?.firstOrNull {
            it.key.equals("Retry-After", ignoreCase = true)
        }?.value?.firstOrNull()
        return retryDelay(info.errorCount, response?.responseCode, after) ?: stop
    }
}
