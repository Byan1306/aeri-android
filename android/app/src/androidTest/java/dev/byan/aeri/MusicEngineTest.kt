// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Regression fixtures captured and committed by Aeri PC; not live search results. */
class MusicEngineTest {
    private fun fixture()=InstrumentationRegistry.getInstrumentation().context.assets
        .open("ytm/search-row.json").use{it.readBytes()}

    @Test fun originalCatalogMetadataCrossesJniWithoutAudio() {
        assertTrue(NativeCore.loaded)
        val page=MusicSearch.decode("Blinding Lights",MusicSearch.Category.SONGS,fixture())
        val track=page.tracks.single()
        assertEquals("_l3v7ZyJZUI",track.id)
        assertEquals("Blinding Lights",track.title)
        assertEquals("Emily Dawn, Vive, Sandy Beach",track.artist)
        assertEquals("UCpTBon3nXs5Y4OuFVr2q6Ug",track.artists.first().id)
        assertEquals("Blinding Lights",track.album?.name)
        assertEquals("MPREb_91LK9pVGLhy",track.album?.id)
        assertEquals(172,track.duration)
        assertEquals(2800L,track.plays)
        assertEquals("https://yt3.googleusercontent.com/JzRduI",track.artwork)
        assertEquals("P3",page.next)
        assertNull(track.authorized(emptyList()))
        val unrelated=Song("unrelated",track.title,track.artist,"https://example.org/audio.ogg")
        val prohibited=unrelated.copy(id="yt",videoId=track.id,uri="https://rr1.googlevideo.com/audio")
        assertNull(track.authorized(listOf(unrelated,prohibited)))
        val linked=unrelated.copy(id="authorized",videoId=track.id)
        assertEquals(linked,track.authorized(listOf(unrelated,prohibited,linked)))
        assertEquals(listOf(linked),page.playableQueue(listOf(unrelated,prohibited,linked)))
    }

    @Test fun originalSearchRequestContractAndNoSilentFallback() {
        val songs=MusicSearch.Category.SONGS
        val query="Música & 🎵"
        val plan=MusicSearch.plan(query,songs,null)
        assertEquals(query,plan.getString("query"))
        assertNotEquals(plan.getString("params"),MusicSearch.plan(query,MusicSearch.Category.VIDEOS,null).getString("params"))
        assertFalse(MusicSearch.plan(query,MusicSearch.Category.TOP,null).has("params"))
        assertEquals("P3",MusicSearch.plan(query,songs,"P3").getString("continuation"))
        assertTrue(runCatching{MusicSearch.request("",songs,plan)}.exceptionOrNull() is MusicSearch.NotAuthorized)
        assertTrue(runCatching{MusicSearch.request("https://music.youtube.com/youtubei/v1/search",songs,plan)}.isFailure)
        assertTrue(runCatching{MusicSearch.decode(query,songs,"""{"error":{"code":403}}""".toByteArray())}.isFailure)
        assertTrue(runCatching{MusicSearch.decode(query,songs,"""{"items":[]}""".toByteArray())}.isFailure)
        runBlocking {
            var calls=0
            val page=MusicSearch.search(query,songs,"P3"){body ->
                calls++
                assertEquals("P3",body.getString("continuation"))
                fixture()
            }
            assertEquals(1,calls)
            assertNull(page.next) // repeated token is terminal, not an infinite loop
            assertEquals("_l3v7ZyJZUI",page.tracks.single().id)
            assertTrue(runCatching{MusicSearch.search(query,songs,null,"")}.exceptionOrNull() is MusicSearch.NotAuthorized)
        }
    }
}
