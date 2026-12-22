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

/** A source selection replaces the queue with a single, session-only item. */
internal object SourcePlayback {
    @Volatile var active: AeriSource.Ticket? = null
    fun song(id: String?) = active?.song?.takeIf { it.id == id }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class AeriMediaSources(
    context: Context,
    private val upstream: DataSource.Factory = OkHttpDataSource.Factory(SourceHttp.client).setUserAgent(MusicSearch.USER_AGENT),
    private val regular: MediaSource.Factory = DefaultMediaSourceFactory(context)
) : MediaSource.Factory by regular {
    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        if (uri?.scheme != "aerisource") return regular.createMediaSource(mediaItem)
        val ticket = SourcePlayback.active?.takeIf {
            it.song.id == mediaItem.mediaId && it.song.uri == uri.toString()
        }
        val loader = ResolvingDataSource.Factory(upstream) { request ->
            val url = if (request.uri == uri) ticket?.resolve() else request.uri.toString()
            // Also check all DASH subrequests. The upstream only speaks HTTPS.
            if (url == null || !SourceHttp.allowed(url)) throw IOException("Source unavailable")
            request.withUri(Uri.parse(url))
        }
        return DefaultMediaSourceFactory(loader).createMediaSource(mediaItem)
    }
}
