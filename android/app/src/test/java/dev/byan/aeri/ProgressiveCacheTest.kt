// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressiveCacheTest {
    @Test fun keysAreStableAndCacheLimitIsBounded() {
        val url = "https://audio.example.org/track.mp3"
        assertEquals(64, ProgressiveCache.key(url).length)
        assertEquals(ProgressiveCache.key(url), ProgressiveCache.key(url))
        assertTrue(ProgressiveCache.MAX_BYTES in 1..1_000_000_000)
    }

    @Test fun onlyDirectHttpsMediaIsPrepared() {
        assertTrue(VideoLink.direct("https://audio.example.org/track.flac"))
        assertEquals(false, VideoLink.direct("http://audio.example.org/track.flac"))
        assertEquals(false, VideoLink.direct("file:///tmp/track.mp3"))
    }
}
