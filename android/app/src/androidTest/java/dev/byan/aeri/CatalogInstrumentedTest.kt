// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogInstrumentedTest {
    private val json="""{"version":1,"tracks":[{"title":"Fixture","artist":"Test","audioUrl":"https://example.org/a.mp3","downloadAllowed":true,"videoId":"abcdefghijk","lyrics":"[00:01]hello"}]}"""
    @Test fun desktopCatalogIsMetadataOnly(){
        val response=JSONObject("""{"tracks":[{"id":"abcdefghijk","title":"Fixture","artist":"Artist","duration":42,"url":"https://example.org/private"}]}""")
        val track=DesktopCatalog.parse(response).single()
        assertEquals("https://music.youtube.com/watch?v=abcdefghijk",track.musicUrl)
        assertEquals("Artist",track.artist)
        assertEquals(42,track.duration)
        assertTrue(runCatching{DesktopCatalog.parse(JSONObject("""{"tracks":[{"id":"https://example.org","title":"Invalid"}]}"""))}.isFailure)
    }
    @Test fun catalogValidAndStable(){
        val a=Catalog.parse(json).single()
        assertEquals(a.id,Catalog.parse(json).single().id)
        assertTrue(a.downloadable)
        assertEquals("abcdefghijk",a.videoId)
        assertEquals("[00:01]hello",a.lyrics)
        assertTrue(runCatching{Catalog.parse(json.replace("https://","file://"))}.isFailure)
    }
    @Test fun jamendoRespectsDownloadPermission(){
        val response="""{"headers":{"status":"success"},"results":[
            {"id":"10","name":"Allowed","artist_name":"Artist","audio":"https://example.org/a.mp3","audiodownload":"https://example.org/d.mp3","audiodownload_allowed":true},
            {"id":"11","name":"Denied","artist_name":"Artist","audio":"https://example.org/b.mp3","audiodownload":"https://example.org/e.mp3","audiodownload_allowed":false}]}"""
        val tracks=Jamendo.parse(response)
        assertEquals(2,tracks.size)
        assertTrue(tracks[0].downloadable)
        assertEquals("https://example.org/d.mp3",tracks[0].downloadUrl)
        assertFalse(tracks[1].downloadable)
        assertEquals("",tracks[1].downloadUrl)
        assertEquals("https://www.jamendo.com/track/10",tracks[0].sourceUrl)
    }
    @Test fun portableRoundTripPreservesLocalFiles(){
        val a=Catalog.parse(json).single()
        val local=Song("local","Private","Test","content://private/song")
        val playlist=Playlist("p","Mix",listOf(a.id,local.id))
        val encoded=PortableLibrary.encode(listOf(a.copy(offlineUri="file:///private"),local),listOf(playlist))
        val snapshot=PortableLibrary.decode(encoded)
        assertEquals(1,snapshot.songs.size)
        assertEquals("",snapshot.songs.single().offlineUri)
        assertEquals(listOf(a.id),snapshot.playlists.single().tracks)
        val merged=PortableLibrary.merge(LibrarySnapshot(listOf(a,local),listOf(playlist)),snapshot)
        assertEquals(2,merged.songs.size)
        assertEquals(2,merged.playlists.single().tracks.size)
    }
    @Test fun desktopHistoryImportsIdempotently(){
        val t=Catalog.parse(json).single()
        val history="""{"video_id":"abcdefghijk","started_ms":1234,"counted":true}
{"video_id":"abcdefghijk","started_ms":5678,"counted":true}
{"video_id":"unknown","started_ms":42,"counted":true}"""
        val (first,ignored)=PortableLibrary.desktopHistory(history,listOf(t))
        assertEquals(2,first.single().plays)
        assertEquals(5678L,first.single().recent)
        assertEquals(1,ignored)
        assertEquals(first,PortableLibrary.desktopHistory(history,first).first)
    }
    @Test fun desktopExportMatchesOnlyAuthorizedTracks(){
        val track=Catalog.parse(json).single()
        val exported=JSONObject("""{"name":"Desktop list","tracks":[{"videoId":"abcdefghijk"},{"videoId":"unavailable"}]}""")
        val (playlist,missing)=PortableLibrary.desktopPlaylist(exported,listOf(track))
        assertEquals(listOf(track.id),playlist.tracks)
        assertEquals(1,missing)
    }
}
