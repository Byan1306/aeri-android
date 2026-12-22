// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudCredentialsTest {
    @Test fun pairingPersistsEncryptedAndDisconnectForgets(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val credentials=CloudCredentials(context)
        credentials.clear()
        try{
            val secret=CloudCipher.generateKey()
            credentials.save("https://example.com",secret,true)
            val restored=CloudCredentials(context).restore()
            assertEquals(CloudCredentials.Pairing("https://example.com",secret,true),restored)
            assertFalse(context.getSharedPreferences("cloud_pairing",0).all.toString().contains(secret))
            credentials.automatic(false)
            assertEquals(false,credentials.restore()?.automatic)
            credentials.clear()
            assertNull(credentials.restore())
        }finally{credentials.clear()}
    }
}
