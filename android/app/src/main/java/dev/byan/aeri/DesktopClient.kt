// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import org.json.JSONObject
import java.net.URL
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** Pairs to a TLS bridge by its explicitly supplied certificate hash.
 * The secret and the pin are held in memory and discarded on disconnect. */
class DesktopClient(address:String, fingerprint:String, private val token:String, vpnAddress:String="") {
    private val endpoints=BridgeEndpoint.configured(address,vpnAddress)
    @Volatile private var activeIndex=0
    @Volatile private var connected=false
    @Volatile private var lastPreferredProbe=0L
    val activeRoute:String get()=if(connected)endpoints[activeIndex].kind else ""
    private class HttpFailure(status:Int):java.io.IOException("Desktop rejected the request ($status)")
    private val expected = fingerprint.replace(":","").trim().lowercase().also {
        require(it.matches(Regex("[0-9a-f]{64}"))) { "Invalid SHA-256 certificate fingerprint" }
    }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    init {
        require(token.length in 32..128 && token.matches(Regex("[a-zA-Z0-9_-]+"))) { "Invalid pairing token" }
    }
    private val tls=SSLContext.getInstance("TLS").apply {
        init(null, arrayOf<X509TrustManager>(object:X509TrustManager{
            override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw CertificateException("Client authentication not supported")}
            override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
                val cert=chain.firstOrNull()?:throw CertificateException("Missing certificate")
                cert.checkValidity()
                if(!MessageDigest.isEqual(expected,MessageDigest.getInstance("SHA-256").digest(cert.encoded)))
                    throw CertificateException("Desktop certificate fingerprint mismatch")
            }
        }),null)
    }
    private fun requestAt(index:Int,path:String,body:JSONObject?=null):JSONObject {
        val base=endpoints[index].url
        val connection=URL(base.toString()+path).openConnection() as HttpsURLConnection
        try {
            connection.sslSocketFactory=tls.socketFactory
            // Identity is established by the exact manually paired certificate, not a public DNS name.
            connection.hostnameVerifier=javax.net.ssl.HostnameVerifier { host,_ -> host.equals(base.host,true) }
            connection.instanceFollowRedirects=false
            connection.connectTimeout=4000;connection.readTimeout=if(path=="/catalog")22000 else 4000
            connection.setRequestProperty("Authorization","Bearer $token")
            if(body!=null){
                val bytes=body.toString().toByteArray(Charsets.UTF_8)
                connection.requestMethod="POST";connection.doOutput=true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type","application/json")
                connection.outputStream.use{it.write(bytes)}
            }
            val status=connection.responseCode
            if(status==200||status==409||status==503){activeIndex=index;connected=true}
            if(status!=200)throw HttpFailure(status)
            val bytes=connection.inputStream.use { stream ->
                val out=java.io.ByteArrayOutputStream()
                val buf=ByteArray(4096)
                while(true){val n=stream.read(buf);if(n<0)break;if(out.size()+n>2*1024*1024)throw java.io.IOException("Response too large");out.write(buf,0,n)}
                out.toByteArray()
            }
            return JSONObject(bytes.toString(Charsets.UTF_8))
        }finally{connection.disconnect()}
    }
    /** Read-only requests may fail over. Never replay a toggle/seek/write after an ambiguous failure. */
    private fun request(path:String,body:JSONObject?=null):JSONObject {
        if(body!=null)return requestAt(activeIndex,path,body)
        var preferred=activeIndex
        val now=android.os.SystemClock.elapsedRealtime()
        // Recheck LAN occasionally after failover, rather than permanently favoring the VPN.
        if(preferred!=0&&endpoints.size>1&&now-lastPreferredProbe>=60000L){
            preferred=0;lastPreferredProbe=now
        }else if(preferred==0)lastPreferredProbe=now
        val order=listOf(preferred)+endpoints.indices.filter{it!=preferred}
        var failure:java.io.IOException?=null
        for(index in order){
            try{return requestAt(index,path)}
            catch(e:HttpFailure){throw e}
            catch(e:java.io.IOException){failure=e}
        }
        connected=false
        throw failure?:java.io.IOException("Desktop unreachable")
    }
    fun state()=request("/state")
    fun library()=request("/library")
    fun saveLibrary(revision:Int, library:JSONObject)=request("/library",JSONObject().put("revision",revision).put("library",library))
    fun searchCatalog(query:String):List<DesktopTrack>{
        require(query.trim().length in 1..200)
        return DesktopCatalog.parse(request("/catalog",JSONObject().put("query",query.trim())))
    }
    fun enqueueOnPC(id:String,next:Boolean=false):JSONObject{
        require(DesktopCatalog.validId(id))
        return request("/command",JSONObject().put("cmd","enqueue").put("value",id).put("next",next))
    }
    fun jumpOnPC(index:Int,id:String):JSONObject{
        require(index in 0..100000&&DesktopCatalog.validId(id))
        return request("/command",JSONObject().put("cmd","jump").put("value",index).put("id",id))
    }
    fun command(cmd:String,value:Double?=null)=request("/command",JSONObject().put("cmd",cmd).apply{if(value!=null)put("value",value)})
}
