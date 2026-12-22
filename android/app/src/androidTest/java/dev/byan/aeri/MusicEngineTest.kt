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
        val commons = MusicSearch.request(query,null,"2",locale)
        assertEquals("2",commons.url.queryParameter("page"))
        assertEquals("12",commons.url.queryParameter("page_size"))
        assertEquals("wikimedia_audio",commons.url.queryParameter("source"))
        assertEquals("cc0,pdm",commons.url.queryParameter("license"))
        val error="""{"error":{"code":"cirrussearch-too-busy-error"}}"""
        assertTrue(runCatching{MusicSearch.decode("test",false,error.toByteArray())}.exceptionOrNull() is MusicSearch.ProviderBusy)
        assertNull(commons.header("X-Goog-Api-Key"))
    }

    @Test fun discoverOnlyVerifiedCommonsCandidates() {
        val payload="""{"page":1,"page_count":3,"results":[
            {"source":"wikimedia_audio","license":"cc0","filetype":"ogg","foreign_landing_url":"https://commons.wikimedia.org/w/index.php?curid=42"},
            {"source":"wikimedia_audio","license":"pdm","filetype":"mid","foreign_landing_url":"https://commons.wikimedia.org/w/index.php?curid=43"},
            {"source":"wikimedia_audio","license":"by","filetype":"ogg","foreign_landing_url":"https://commons.wikimedia.org/w/index.php?curid=44"},
            {"source":"wikimedia_audio","license":"cc0","filetype":"ogg","foreign_landing_url":"https://commons.wikimedia.org.example/w/index.php?curid=45"},
            {"source":"wikimedia_audio","license":"cc0","filetype":"ogg","foreign_landing_url":"https://user@commons.wikimedia.org/w/index.php?curid=46"}]}"""
        val discovery=MusicSearch.discover(payload.toByteArray(),1)
        assertEquals(listOf("42"),discovery.ids)
        assertEquals("2",discovery.next)
        val verify=MusicSearch.verifyRequest(discovery.ids)
        assertEquals("commons.wikimedia.org",verify.url.host)
        assertEquals("42",verify.url.queryParameter("pageids"))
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
        try {
            assertTrue(SourcePlayback.setRecordings(listOf(song)))
            assertEquals(song,SourcePlayback.song(song.id))
            assertFalse(SourcePlayback.setRecordings(listOf(song.copy(licenseUrl=""))))
            assertFalse(SourcePlayback.setRecordings(listOf(song.copy(uri="https://example.org/test.ogg"))))
        } finally { SourcePlayback.clear() }
        val yt = MusicSearch.decode("test",true,
            """{"items":[{"id":{"videoId":"Abc123-_xyz"},"snippet":{"title":"A &amp; B","thumbnails":{"high":{"url":"https://i.ytimg.com/vi/Abc123-_xyz/hqdefault.jpg"}}}}]}""".toByteArray())
        assertEquals("A & B",yt.videos.single().title)
        assertEquals("https://i.ytimg.com/vi/Abc123-_xyz/hqdefault.jpg",yt.videos.single().artwork)
        assertTrue(yt.audio.isEmpty())
        assertNull(yt.next)
    }
}
