// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Assert.*
import org.junit.Test

class PlaybackRouteTest {
    @Test fun nativeLinksChooseExplicitMatchesAndDropTrackingData() {
        val link=requireNotNull(VideoLink.parse("https://music.youtube.com/watch?v=Abc123-_xyz&t=1m30s&si=discard"))
        assertEquals(90,link.seconds)
        assertEquals("https://www.youtube.com/embed/Abc123-_xyz?playsinline=1&autoplay=0&start=90",link.embeddedUrl)
        val song=Song("a","Track","Artist","https://example.org/test.mp3",videoId=link.id)
        val download=song.copy(id="b",offlineUri="file:///test.mp3")
        assertEquals(download,link.authorized(listOf(song,download)))
        assertNull(link.authorized(listOf(song.copy(videoId=""),song.copy(uri=link.embeddedUrl))))
        assertNull(VideoLink.parse("https://youtu.be.example/Abc123-_xyz"))
        assertFalse(VideoLink.direct("https://music.youtube.com/watch?v=Abc123-_xyz"))
        assertFalse(VideoLink.direct("https://x.googlevideo.com/media"))
    }
}
