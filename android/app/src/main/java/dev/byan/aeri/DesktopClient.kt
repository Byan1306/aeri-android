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
class DesktopClient(address:String, fingerprint:String, private val token:String) {
    private val base = URL(address.trim().trimEnd('/'))
    private val expected = fingerprint.replace(":","").trim().lowercase().also {
        require(it.matches(Regex("[0-9a-f]{64}"))) { "Invalid SHA-256 certificate fingerprint" }
    }.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    init {
        require(base.protocol=="https" && base.host.isNotBlank() && base.userInfo==null &&
            base.path.isEmpty() && base.query==null && base.ref==null) { "Use the HTTPS address printed by the desktop bridge" }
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
    private fun request(path:String,body:JSONObject?=null):JSONObject {
        val connection=URL(base.toString()+path).openConnection() as HttpsURLConnection
        try {
            connection.sslSocketFactory=tls.socketFactory
            // Identity is established by the exact manually paired certificate, not a public DNS name.
            connection.hostnameVerifier=javax.net.ssl.HostnameVerifier { host,_ -> host.equals(base.host,true) }
            connection.instanceFollowRedirects=false
            connection.connectTimeout=4000;connection.readTimeout=4000
            connection.setRequestProperty("Authorization","Bearer $token")
            if(body!=null){connection.requestMethod="POST";connection.doOutput=true;connection.setRequestProperty("Content-Type","application/json");connection.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}}
            if(connection.responseCode!=200)throw java.io.IOException("Desktop unavailable or rejected authentication (${connection.responseCode})")
            val bytes=connection.inputStream.use { stream ->
                val out=java.io.ByteArrayOutputStream()
                val buf=ByteArray(4096)
                while(true){val n=stream.read(buf);if(n<0)break;if(out.size()+n>2*1024*1024)throw java.io.IOException("Response too large");out.write(buf,0,n)}
                out.toByteArray()
            }
            return JSONObject(bytes.toString(Charsets.UTF_8))
        }finally{connection.disconnect()}
    }
    fun state()=request("/state")
    fun library()=request("/library")
    fun saveLibrary(revision:Int, library:JSONObject)=request("/library",JSONObject().put("revision",revision).put("library",library))
    fun command(cmd:String,value:Double?=null)=request("/command",JSONObject().put("cmd",cmd).apply{if(value!=null)put("value",value)})
}
