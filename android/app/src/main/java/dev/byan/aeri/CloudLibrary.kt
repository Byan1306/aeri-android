// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.json.JSONObject
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** An encrypted library group on an independently hosted HTTPS service.
 * A per-group random key stays on the paired devices; the server stores ciphertext. */
class CloudLibrary(address:String,keyText:String,private val storage:java.io.File?=null) {
    private val key=CloudCipher.key(keyText)
    private val base=URI(address.trim().trimEnd('/')).also{
        require(it.scheme=="https"&&!it.host.isNullOrBlank()&&it.userInfo==null&&
            it.rawPath.isNullOrEmpty()&&it.rawQuery==null&&it.rawFragment==null){"Enter the HTTPS sync server address"}
    }.toString()
    private val id=CloudCipher.derive(key,"aeri-cloud-id-v1")
    private val token=CloudCipher.derive(key,"aeri-cloud-auth-v1")
    private val path="$base/v1/library/$id"
    private val baseline=storage?.let{java.io.File(it,"cloud-base-"+CloudCipher.derive(key,base+"-baseline"))}
    private fun previous():LibrarySnapshot?=baseline?.takeIf{it.isFile}?.let{
        require(it.length()<=CloudCipher.MAX_PLAINTEXT+32){"Invalid sync baseline"}
        PortableLibrary.decode(JSONObject(CloudCipher.decrypt(it.readBytes(),key).toString(Charsets.UTF_8)))
    }
    fun confirm(result:LibrarySnapshot){
        val file=baseline?:return
        val blob=CloudCipher.encrypt(PortableLibrary.encode(result.songs,result.playlists).toString().toByteArray(Charsets.UTF_8),key)
        val atomic=android.util.AtomicFile(file)
        val out=atomic.startWrite()
        try{out.write(blob);atomic.finishWrite(out)}catch(e:Exception){atomic.failWrite(out);throw e}
    }
    fun forget(){baseline?.let{android.util.AtomicFile(it).delete()}}
    internal data class Http(val status:Int,val data:ByteArray,val revision:String?)
    internal fun interface Transport {
        fun exchange(body: ByteArray?, revision: String?, delete: Boolean): Http
    }
    private var transport = Transport(::https)
    internal constructor(address:String, key:String, dir:java.io.File?, service:Transport):
        this(address,key,dir) { transport=service }
    private fun request(body:ByteArray?=null,revision:String?=null,delete:Boolean=false) =
        transport.exchange(body,revision,delete)
    private fun https(body:ByteArray?=null,revision:String?=null,delete:Boolean=false):Http{
        val connection=URL(path).openConnection() as HttpsURLConnection
        try{
            connection.instanceFollowRedirects=false;connection.connectTimeout=8000;connection.readTimeout=12000
            connection.setRequestProperty("Authorization","Bearer $token")
            if(body!=null||delete){
                if(revision==null)connection.setRequestProperty("If-None-Match","*")
                else connection.setRequestProperty("If-Match",revision)
            }
            if(delete)connection.requestMethod="DELETE"
            if(body!=null){
                connection.requestMethod="PUT";connection.doOutput=true
                connection.setFixedLengthStreamingMode(body.size)
                connection.setRequestProperty("Content-Type","application/octet-stream")
                connection.outputStream.use{it.write(body)}
            }
            val status=connection.responseCode
            val bytes=if(status==200&&body==null&&!delete)connection.inputStream.use{input->
                val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192)
                while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=CloudCipher.MAX_PLAINTEXT+32){"Cloud backup too large"};out.write(buf,0,n)}
                out.toByteArray()
            }else byteArrayOf()
            return Http(status,bytes,connection.getHeaderField("ETag"))
        }finally{connection.disconnect()}
    }
    private data class Remote(val revision:String?,val library:LibrarySnapshot)
    private fun pull():Remote{
        val response=request()
        if(response.status==404)return Remote(null,LibrarySnapshot(emptyList(),emptyList()))
        require(response.status==200){"Cloud read failed (HTTP ${response.status})"}
        val revision=response.revision
        require(revision!=null&&revision.matches(Regex("\"[0-9a-f]{32}\""))){"Invalid cloud revision"}
        val plain=try{CloudCipher.decrypt(response.data,key).toString(Charsets.UTF_8)}
            catch(_:javax.crypto.AEADBadTagException){throw IllegalArgumentException("Wrong encryption key or damaged backup")}
        return Remote(revision,PortableLibrary.decode(JSONObject(plain)))
    }
    fun sync(local:LibrarySnapshot):LibrarySnapshot{
        val base = previous()
        var seen = base != null
        repeat(3) {
            val remote = pull()
            // A delete during a conflict must never turn into a fresh upload.
            check(!seen || remote.revision != null) {
                "Backup removed. Disconnect and reconnect to start a new backup."
            }
            seen = seen || remote.revision != null
            val merged = CloudMerge.reconcile(base,local,remote.library)
            val portable = PortableLibrary.encode(merged.songs,merged.playlists)
            if(remote.revision != null && equivalent(PortableLibrary.decode(portable),remote.library))
                return merged
            val body = CloudCipher.encrypt(portable.toString().toByteArray(Charsets.UTF_8),key)
            val response = request(body,remote.revision)
            if(response.status == 409 || response.status == 412) return@repeat
            require(response.status == 200 || response.status == 201) {
                "Cloud write failed (HTTP ${response.status})"
            }
            return merged
        }
        error("Cloud changed repeatedly. Try again later.")
    }
    private fun equivalent(a:LibrarySnapshot,b:LibrarySnapshot):Boolean =
        a.songs.sortedBy{it.id}==b.songs.sortedBy{it.id} &&
            a.playlists.map{it.copy(tracks=it.tracks.distinct())}.sortedBy{it.id}==
            b.playlists.map{it.copy(tracks=it.tracks.distinct())}.sortedBy{it.id}
    fun remove(){
        val remote=pull()
        if(remote.revision==null){forget();return}
        val result=request(revision=remote.revision,delete=true)
        require(result.status==204){"Cloud backup changed or could not be deleted"};forget()
    }
}
