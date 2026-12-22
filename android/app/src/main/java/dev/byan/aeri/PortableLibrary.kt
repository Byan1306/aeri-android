// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class LibrarySnapshot(val songs: List<Song>, val playlists: List<Playlist>)
object PortableLibrary {
    /** Local file permissions, paths, and downloaded copies are never sent to other devices. */
    fun encode(songs: List<Song>, playlists: List<Playlist>): JSONObject {
        val shared = songs.filter { Catalog.https(it.uri) }
        val ids = shared.map { it.id }.toSet()
        return JSONObject().put("version",1)
            .put("songs",JSONArray(shared.map { it.copy(offlineUri="").json() }))
            .put("playlists",JSONArray(playlists.map { it.copy(tracks=it.tracks.filter(ids::contains)).json() }))
    }
    fun decode(root: JSONObject): LibrarySnapshot {
        require(root.getInt("version")==1) { "Unsupported library version" }
        val songs=root.getJSONArray("songs"); val lists=root.getJSONArray("playlists")
        require(songs.length()<=5000 && lists.length()<=1000)
        val tracks=List(songs.length()){Song.from(songs.getJSONObject(it)).copy(offlineUri="")}
        require(tracks.all { Catalog.https(it.uri) && it.id.isNotBlank() && it.title.isNotBlank() })
        require(tracks.map { it.id }.distinct().size==tracks.size)
        val ids=tracks.map{it.id}.toSet()
        val playlists=List(lists.length()){Playlist.from(lists.getJSONObject(it))}.map{it.copy(tracks=it.tracks.filter(ids::contains))}
        require(playlists.map{it.id}.distinct().size==playlists.size)
        return LibrarySnapshot(tracks,playlists)
    }
    /** Non-destructive pull: preserve local content, union playlists, latest listening date. */
    fun merge(local: LibrarySnapshot, remote: LibrarySnapshot): LibrarySnapshot {
        val byUri=local.songs.associateBy{it.uri}.toMutableMap()
        val remap=mutableMapOf<String,String>()
        val occupied=local.songs.map{it.id}.toMutableSet()
        remote.songs.forEach { r ->
            val l=byUri[r.uri]
            val merged=if(l==null){
                val id=if(occupied.add(r.id))r.id else UUID.randomUUID().toString().also{occupied.add(it)}
                r.copy(id=id)
            } else l.copy(favorite=l.favorite||r.favorite, plays=maxOf(l.plays,r.plays), recent=maxOf(l.recent,r.recent), lyrics=l.lyrics.ifBlank{r.lyrics})
            byUri[r.uri]=merged; remap[r.id]=merged.id
        }
        val lists=local.playlists.associateBy{it.id}.toMutableMap()
        for (r in remote.playlists) {
            val ids=r.tracks.mapNotNull(remap::get)
            val l=lists[r.id]
            lists[r.id]=if(l==null)r.copy(tracks=ids) else l.copy(tracks=(l.tracks+ids).distinct())
        }
        return LibrarySnapshot(byUri.values.toList(),lists.values.toList())
    }

    /** Upstream history export is newline-delimited JSON. Merge totals idempotently rather than
     * duplicating plays on repeated imports; never transfer account identifiers. */
    fun desktopHistory(text:String,songs:List<Song>):Pair<List<Song>,Int>{
        val known=songs.filter{it.videoId.isNotBlank()}.map{it.videoId}.toSet()
        val counts=mutableMapOf<String,Int>()
        val latest=mutableMapOf<String,Long>()
        var ignored=0
        for(line in text.lineSequence().filter{it.isNotBlank()}){
            val obj=JSONObject(line)
            val id=obj.optString("video_id")
            if(id !in known){ignored++;continue}
            if(obj.optBoolean("counted"))counts[id]=(counts[id]?:0)+1
            latest[id]=maxOf(latest[id]?:0,obj.optLong("started_ms"))
        }
        return songs.map{s->if(s.videoId in latest)s.copy(plays=maxOf(s.plays,counts[s.videoId]?:0),recent=maxOf(s.recent,latest[s.videoId]?:0))else s} to ignored
    }

    /** Imports metadata exported by the upstream desktop app, but only matches authorized audio already present. */
    fun desktopPlaylist(root: JSONObject, songs: List<Song>): Pair<Playlist,Int> {
        val rows=root.getJSONArray("tracks"); require(rows.length()<=5000)
        val known=songs.filter{it.videoId.isNotBlank()}.associateBy{it.videoId}
        val tracks=List(rows.length()){known[rows.getJSONObject(it).optString("videoId")]?.id}
        return Playlist(UUID.randomUUID().toString(),root.getString("name").take(512),tracks.filterNotNull()) to tracks.count{it==null}
    }
}
