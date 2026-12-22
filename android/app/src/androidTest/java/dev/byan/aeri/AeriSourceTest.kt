// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AeriSourceTest {
    @Test fun originalMatcherFallsBackAndRenewsWithoutPersistingUrls() = runBlocking {
        var now = System.currentTimeMillis() / 1000
        var streams = 0
        val requests = mutableListOf<String>()
        val client = AeriSource(fetch = { url ->
            requests += url
            JSONObject(when {
                url.contains("/manifest.json") -> """{"id":"demo","resources":["search","stream"]}"""
                url.contains("New+Order") -> """{"tracks":[]}"""
                url.contains("/search?q=Blue+Monday&") -> """{"tracks":[
                    {"id":"a","title":"Blue Monday (Live)","artist":"New Order","duration":447},
                    {"id":"b/2","title":"Blue Monday","artist":"New Order","album":"Substance","artworkUrl":"https://audio.example.org/cover.jpg","duration":447}]}"""
                url.contains("/stream/b%2F2?") -> {
                    streams++
                    """{"url":"https://audio.example.org/song?ticket=$streams","expiresAt":${now+60}}"""
                }
                else -> error("Unexpected request")
            })
        }, clock = { now })
        val hit = client.search("https://example.org/api/manifest.json", "Blue Monday", "New Order", 447).single()
        assertEquals(3, requests.size)
        assertEquals("Blue Monday", hit.title)
        assertEquals("Substance",hit.album)
        assertEquals("https://audio.example.org/cover.jpg",hit.artwork)
        val ticket = client.prepare(hit)
        assertTrue(ticket.resolve().endsWith("ticket=1"))
        assertEquals("Substance",ticket.song.album)
        assertFalse(ticket.song.json().toString().contains("stream/b"))
        assertFalse(ticket.song.json().toString().contains("ticket"))
        now += 56
        assertTrue(ticket.resolve().endsWith("ticket=2"))
        assertEquals(2, streams)
    }

    @Test fun inlineDashExpiresAndNestedLocalRequestsAreDenied() = runBlocking {
        var now = System.currentTimeMillis() / 1000
        val client = AeriSource(fetch = { url ->
            if (url.contains("/manifest.json")) JSONObject("""{"id":"demo","resources":["search"]}""")
            else JSONObject("""{"tracks":[{"id":"1","title":"Demo","manifest":"dash","expiresAt":${now+60},
                 "streamURL":"https://audio.example.org/manifest"}]}""")
        }, clock = { now })
        val ticket = client.prepare(client.search("https://example.org", "Demo").single())
        assertTrue(ticket.song.uri.endsWith(".mpd"))
        assertTrue(SourceHttp.allowed(ticket.resolve()))
        assertFalse(SourceHttp.allowed("file:///data/private"))
        assertFalse(SourceHttp.allowed("https://127.0.0.1/segment"))
        assertFalse(SourceHttp.allowed("https://video.googlevideo.com/segment"))
        now += 60
        assertTrue(runCatching { ticket.resolve() }.exceptionOrNull() is IOException)
    }
}
