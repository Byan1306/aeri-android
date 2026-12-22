// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudMergeTest {
    private fun song(id:String,favorite:Boolean=false)=Song(id,id,"Artist","https://example.org/$id",favorite=favorite)
    private fun library(songs:List<Song>,tracks:List<String>)=LibrarySnapshot(songs,listOf(Playlist("p","List",tracks)))
    @Test fun removesTracksAndUnlikesWhileKeepingIndependentAdditions(){
        val base=library(listOf(song("a",true),song("b"),song("c")),listOf("a","b","c"))
        val local=library(listOf(song("a"),song("c"),song("d")),listOf("c","a","d"))
        val remote=library(listOf(song("a",true),song("b"),song("c"),song("e")),listOf("a","b","c","e"))
        val result=CloudMerge.reconcile(base,local,remote)
        assertEquals(listOf("a","c","d","e"),result.songs.map{it.id})
        assertFalse(result.songs.first().favorite)
        assertEquals(listOf("c","a","d","e"),result.playlists.single().tracks)
        assertTrue(CloudMerge.reconcile(base,local.copy(playlists=emptyList()),remote).playlists.isEmpty())
    }
    @Test fun localFilesNeverDeletedByRemote(){
        val localFile=Song("local","Local","Artist","content://music/local")
        val base=library(listOf(song("a")),listOf("a"))
        val local=library(listOf(song("a"),localFile),listOf("a","local"))
        val remote=library(emptyList(),emptyList())
        val result=CloudMerge.reconcile(base,local,remote)
        assertEquals(listOf(localFile),result.songs)
        assertEquals(listOf("local"),result.playlists.single().tracks)
    }
}
