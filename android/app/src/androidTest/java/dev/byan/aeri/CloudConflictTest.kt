// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.junit.Assert.*
import org.junit.Test

class CloudConflictTest {
    private val address = "https://example.invalid"
    private val key = CloudCipher.generateKey()
    private fun snapshot(id:String) = LibrarySnapshot(
        listOf(Song(id,id,"artist","https://example.invalid/$id.ogg")), emptyList())

    @Test fun twoWritersRetryWithFreshCiphertextAndRevision() {
        var blob:ByteArray? = null
        var rev:String? = null
        var attempts=0
        var race=true
        val server=CloudLibrary.Transport { body, expected, _ ->
            if(body==null) {
                if(blob==null) CloudLibrary.Http(404,byteArrayOf(),null)
                else CloudLibrary.Http(200,requireNotNull(blob),rev)
            } else {
                attempts++
                if(race) {
                    race=false
                    val other=snapshot("second")
                    blob=CloudCipher.encrypt(PortableLibrary.encode(other.songs,other.playlists)
                        .toString().toByteArray(),CloudCipher.key(key))
                    rev="\""+"a".repeat(32)+"\""
                    CloudLibrary.Http(412,byteArrayOf(),null)
                } else {
                    assertEquals(rev,expected)
                    blob=body
                    rev="\""+"b".repeat(32)+"\""
                    CloudLibrary.Http(200,byteArrayOf(),rev)
                }
            }
        }
        val a=CloudLibrary(address,key,null,server)
        val b=CloudLibrary(address,key,null,server)
        val result=a.sync(snapshot("first"))
        assertEquals(setOf("first","second"),result.songs.map{it.id}.toSet())
        assertEquals(result,b.sync(LibrarySnapshot(emptyList(),emptyList())))
        assertEquals(2,attempts)
    }

    @Test fun repeatedConflictsAreBounded() {
        var puts=0
        val client=CloudLibrary(address,key,null,CloudLibrary.Transport { body,_,_ ->
            if(body!=null) puts++
            CloudLibrary.Http(if(body==null)404 else 409,byteArrayOf(),null)
        })
        assertTrue(runCatching{client.sync(snapshot("a"))}.exceptionOrNull() is IllegalStateException)
        assertEquals(3,puts)
    }
}
