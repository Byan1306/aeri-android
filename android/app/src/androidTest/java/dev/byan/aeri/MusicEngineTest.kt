// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class MusicEngineTest {
    @Test fun providerBoundariesAndPagination() {
        val locale = Locale.forLanguageTag("es-CR")
        val query = "Música & 🎵"
        val youtube = MusicSearch.request(query,"test-only-key","page+x",locale)
        assertEquals("true",youtube.url.queryParameter("videoEmbeddable"))
        assertEquals("true",youtube.url.queryParameter("videoSyndicated"))
        assertEquals("CR",youtube.url.queryParameter("regionCode"))
        assertEquals("es",youtube.url.queryParameter("relevanceLanguage"))
        assertEquals(query,youtube.url.queryParameter("q"))
        assertEquals("page+x",youtube.url.queryParameter("pageToken"))
        assertFalse(youtube.url.toString().contains("test-only-key"))
        val commons = MusicSearch.request(query,null,"24",locale)
        assertEquals("24",commons.url.queryParameter("gsroffset"))
        assertEquals("12",commons.url.queryParameter("gsrlimit"))
        val error="""{"error":{"code":"cirrussearch-too-busy-error"}}"""
        assertTrue(runCatching{MusicSearch.decode("test",false,error.toByteArray())}.exceptionOrNull() is MusicSearch.ProviderBusy)
        assertNull(commons.header("X-Goog-Api-Key"))
    }

    @Test fun nativeSearchToMediaItem() {
        assertTrue(NativeCore.loaded)
        val data = """{"query":{"pages":[{"pageid":42,"title":"File:Música 🎵.ogg","imageinfo":[{
            "mime":"application/ogg","url":"https://upload.wikimedia.org/wikipedia/commons/a/ab/test.ogg?utm_source=x",
            "extmetadata":{"LicenseShortName":{"value":"CC0"},"Artist":{"value":"<b>A &amp; B</b>"}}}]}]},
            "continue":{"gsroffset":24}}"""
        val page = MusicSearch.decode("test",false,data.toByteArray())
        val song = page.audio.single()
        assertEquals("24",page.next)
        assertEquals("Música 🎵",song.title)
        assertEquals("A & B",song.artist)
        assertEquals("commons-42",song.item().mediaId)
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/a/ab/test.ogg",song.item().localConfiguration?.uri.toString())
        assertFalse(song.downloadable)
        val yt = MusicSearch.decode("test",true,
            """{"items":[{"id":{"videoId":"Abc123-_xyz"},"snippet":{"title":"A &amp; B"}}]}""".toByteArray())
        assertEquals("A & B",yt.videos.single().title)
        assertTrue(yt.audio.isEmpty())
        assertNull(yt.next)
    }
}
