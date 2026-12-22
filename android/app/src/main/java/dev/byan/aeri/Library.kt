// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.Context
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.provider.OpenableColumns
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Song(val id: String, val title: String, val artist: String, val uri: String,
                val album: String = "", val favorite: Boolean = false, val lyrics: String = "",
                val plays: Int = 0, val recent: Long = 0, val artwork: String = "",
                val downloadable: Boolean = false, val offlineUri: String = "", val videoId: String = "", val lyricsUrl: String = "", val downloadUrl: String = "",
                val sourceUrl: String = "", val licenseUrl: String = "") {
    fun item(): MediaItem = MediaItem.Builder().setMediaId(id).setUri(offlineUri.ifBlank { uri })
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).apply { if (Catalog.https(artwork)) setArtworkUri(Uri.parse(artwork)) }.build()).build()
    fun json() = JSONObject().put("id",id).put("title",title).put("artist",artist)
        .put("uri",uri).put("album",album).put("favorite",favorite).put("lyrics",lyrics).put("plays",plays).put("recent",recent).put("artwork",artwork).put("downloadable",downloadable).put("offlineUri",offlineUri).put("videoId",videoId).put("lyricsUrl",lyricsUrl).put("downloadUrl",downloadUrl).put("sourceUrl",sourceUrl).put("licenseUrl",licenseUrl)
    companion object {
        fun from(o: JSONObject) = Song(o.getString("id"),o.getString("title"),o.optString("artist"),
            o.getString("uri"),o.optString("album"),o.optBoolean("favorite"),o.optString("lyrics"),
            o.optInt("plays"),o.optLong("recent"),o.optString("artwork"),o.optBoolean("downloadable"),o.optString("offlineUri"),o.optString("videoId"),o.optString("lyricsUrl"),o.optString("downloadUrl"),o.optString("sourceUrl"),o.optString("licenseUrl"))
    }
}
data class Playlist(val id: String, val name: String, val tracks: List<String>) {
    fun json()=JSONObject().put("id",id).put("name",name).put("tracks",JSONArray(tracks))
    companion object { fun from(o:JSONObject):Playlist { val a=o.getJSONArray("tracks"); return Playlist(o.getString("id"),o.getString("name"),List(a.length()){a.getString(it)}) } }
}
class Library(private val context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    fun songs():List<Song> = runCatching { val a=JSONArray(prefs.getString("songs","[]")); List(a.length()){ Song.from(a.getJSONObject(it)) } }.getOrDefault(emptyList())
    fun playlists():List<Playlist> = runCatching { val a=JSONArray(prefs.getString("playlists","[]")); List(a.length()){ Playlist.from(a.getJSONObject(it)) } }.getOrDefault(emptyList())
    fun save(songs:List<Song>,playlists:List<Playlist>) { prefs.edit().putString("songs",JSONArray(songs.map{it.json()}).toString()).putString("playlists",JSONArray(playlists.map{it.json()}).toString()).apply() }
    fun recordPlay(id:String) {
        val current=songs()
        if(current.none{it.id==id})return
        prefs.edit().putString("songs",JSONArray(current.map{
            if(it.id==id)it.copy(plays=(it.plays.toLong()+1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),recent=System.currentTimeMillis()).json()else it.json()
        }).toString()).apply()
    }
    fun observe(callback:()->Unit):android.content.SharedPreferences.OnSharedPreferenceChangeListener {
        val listener=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,key->if(key=="songs"||key=="playlists")callback()}
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return listener
    }
    fun unobserve(listener:android.content.SharedPreferences.OnSharedPreferenceChangeListener)=prefs.unregisterOnSharedPreferenceChangeListener(listener)
    fun file(uri: Uri): Song {
        val name = context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null } ?: "Audio"
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context,uri)
            return Song(UUID.randomUUID().toString(),retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?:name.substringBeforeLast('.'),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?:"Unknown artist",uri.toString(),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?:"")
        } catch (_:Exception) { return Song(UUID.randomUUID().toString(),name,"Unknown artist",uri.toString()) }
        finally { retriever.release() }
    }
}
