// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Portable binary format: AER1 || 96-bit nonce || AES-256-GCM ciphertext and tag.
 * Key is randomly generated, never derived from a short user password. */
object CloudCipher {
    private val magic="AER1".toByteArray(Charsets.US_ASCII)
    private val aad="aeri-portable-library-v1".toByteArray(Charsets.US_ASCII)
    private val random=SecureRandom()
    const val MAX_PLAINTEXT=700*1024
    fun generateKey():String=Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
    fun key(value:String):ByteArray {
        require(value.trim().matches(Regex("[A-Za-z0-9_-]{43}"))){"Provide a generated 43-character sync key"}
        val key=Base64.getUrlDecoder().decode(value.trim())
        require(key.size==32){"Invalid sync key"}
        return key
    }
    fun derive(key:ByteArray,label:String):String{
        require(key.size==32)
        val mac=javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key,"HmacSHA256"))
        return mac.doFinal(label.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    fun encrypt(data:ByteArray,key:ByteArray):ByteArray{
        require(key.size==32&&data.size<=MAX_PLAINTEXT){"Portable library too large"}
        val nonce=ByteArray(12).also(random::nextBytes)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,nonce))
        cipher.updateAAD(aad)
        return magic+nonce+cipher.doFinal(data)
    }
    fun decrypt(data:ByteArray,key:ByteArray):ByteArray{
        require(key.size==32&&data.size in 32..MAX_PLAINTEXT+32&&data.copyOfRange(0,4).contentEquals(magic)){"Invalid encrypted backup"}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(key,"AES"),GCMParameterSpec(128,data.copyOfRange(4,16)))
        cipher.updateAAD(aad)
        return cipher.doFinal(data.copyOfRange(16,data.size))
    }
}
