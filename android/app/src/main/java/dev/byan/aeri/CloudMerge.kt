// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import java.util.UUID

/** Three-way merge against the last confirmed snapshot. URI is the portable song identity.
 * Deletion wins over concurrent edits; independent additions survive; local wins conflicting edits.
 * The caller retains locally granted file permissions and cached copies. */
object CloudMerge {
    fun reconcile(base:LibrarySnapshot?,local:LibrarySnapshot,remote:LibrarySnapshot):LibrarySnapshot {
        if(base==null)return PortableLibrary.merge(local,remote)
        val b=base.songs.associateBy{it.uri}
        val l=local.songs.associateBy{it.uri}
        val r=remote.songs.associateBy{it.uri}
        val used=local.songs.map{it.id}.toMutableSet()
        val songs=linkedMapOf<String,Song>()
        for(uri in l.keys+r.keys){
            val before=b[uri];val a=l[uri];val z=r[uri]
            // A local-only audio URI is never subject to a remote deletion.
            if(!Catalog.https(uri)){if(a!=null)songs[uri]=a;continue}
            if(before!=null&&(a==null||z==null))continue
            val chosen=when{
                a==null->z!!.copy(id=if(used.add(z.id))z.id else UUID.randomUUID().toString())
                z==null->a
                else->{
                    fun <T> pick(old:T?,x:T,y:T):T=if(old==null||x!=old)x else y
                    a.copy(title=pick(before?.title,a.title,z.title),artist=pick(before?.artist,a.artist,z.artist),
                        album=pick(before?.album,a.album,z.album),favorite=if(before==null)a.favorite||z.favorite else pick(before.favorite,a.favorite,z.favorite),
                        lyrics=pick(before?.lyrics,a.lyrics,z.lyrics),plays=maxOf(a.plays,z.plays),recent=maxOf(a.recent,z.recent),
                        artwork=pick(before?.artwork,a.artwork,z.artwork),downloadable=pick(before?.downloadable,a.downloadable,z.downloadable),
                        videoId=pick(before?.videoId,a.videoId,z.videoId),lyricsUrl=pick(before?.lyricsUrl,a.lyricsUrl,z.lyricsUrl),
                        downloadUrl=pick(before?.downloadUrl,a.downloadUrl,z.downloadUrl),sourceUrl=pick(before?.sourceUrl,a.sourceUrl,z.sourceUrl),
                        licenseUrl=pick(before?.licenseUrl,a.licenseUrl,z.licenseUrl))
                }
            }
            songs[uri]=chosen
        }
        val bLists=base.playlists.associateBy{it.id};val lLists=local.playlists.associateBy{it.id};val rLists=remote.playlists.associateBy{it.id}
        val bIds=base.songs.associate{it.id to it.uri};val lIds=local.songs.associate{it.id to it.uri};val rIds=remote.songs.associate{it.id to it.uri}
        val lists=mutableListOf<Playlist>()
        for(id in lLists.keys+rLists.keys){
            val before=bLists[id];val a=lLists[id];val z=rLists[id]
            if(before!=null&&(a==null||z==null))continue
            val bt=before?.tracks.orEmpty().mapNotNull(bIds::get)
            val at=a?.tracks.orEmpty().mapNotNull(lIds::get)
            val zt=z?.tracks.orEmpty().mapNotNull(rIds::get)
            val excluded=if(before==null||a==null||z==null)emptySet() else {
                val retained=at.toHashSet().apply { retainAll(zt.toHashSet()) }
                bt.filterNot(retained::contains).toSet()
            }
            val aPortable=at.filter(Catalog::https)
            val order=if(before!=null&&aPortable==bt&&z!=null&&zt!=bt)zt+at else at+zt
            val tracks=order.distinct().filterNot(excluded::contains).mapNotNull{songs[it]?.id}
            val name=if(a==null)z!!.name else if(z!=null&&before!=null&&a.name==before.name)z.name else a.name
            lists+=Playlist(id,name,tracks)
        }
        return LibrarySnapshot(songs.values.toList(),lists)
    }
}
