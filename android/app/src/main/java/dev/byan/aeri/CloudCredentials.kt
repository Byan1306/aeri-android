// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Persist only the encrypted pairing key; the wrapping key remains in Android Keystore. */
class CloudCredentials(context: Context) {
    data class Pairing(val address:String,val key:String,val automatic:Boolean)
    private val prefs=context.getSharedPreferences("cloud_pairing",Context.MODE_PRIVATE)
    private val alias="aeri.cloud.pairing.v1"
    private fun store()=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    private fun key(create:Boolean):SecretKey{
        (store().getKey(alias,null) as? SecretKey)?.let{return it}
        require(create){"Cloud pairing key unavailable"}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }
    fun save(address:String,secret:String,automatic:Boolean){
        CloudCipher.key(secret)
        CloudLibrary(address,secret)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key(true))
        cipher.updateAAD(address.toByteArray(Charsets.UTF_8))
        val wrapped=Base64.getEncoder().encodeToString(cipher.iv+cipher.doFinal(secret.trim().toByteArray(Charsets.UTF_8)))
        check(prefs.edit().putString("address",address).putString("wrapped",wrapped).putBoolean("automatic",automatic).commit())
    }
    fun restore():Pairing?{
        val address=prefs.getString("address",null)?:return null
        val wrapped=Base64.getDecoder().decode(prefs.getString("wrapped",null)?:return null)
        require(wrapped.size==71){"Invalid stored cloud pairing"}
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,wrapped.copyOfRange(0,12)))
        cipher.updateAAD(address.toByteArray(Charsets.UTF_8))
        val secret=cipher.doFinal(wrapped.copyOfRange(12,wrapped.size)).toString(Charsets.UTF_8)
        CloudCipher.key(secret)
        return Pairing(address,secret,prefs.getBoolean("automatic",false))
    }
    fun automatic(enabled:Boolean){prefs.edit().putBoolean("automatic",enabled).apply()}
    fun clear(){
        check(prefs.edit().clear().commit())
        store().deleteEntry(alias)
    }
}
