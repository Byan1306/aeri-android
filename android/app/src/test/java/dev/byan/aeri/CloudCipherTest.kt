// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri
import org.junit.Assert.*
import org.junit.Test

class CloudCipherTest {
    @Test fun randomNonceRoundTripAndTamper(){
        val key=CloudCipher.key(CloudCipher.generateKey())
        val data="fixture".toByteArray()
        val a=CloudCipher.encrypt(data,key);val b=CloudCipher.encrypt(data,key)
        assertFalse(a.contentEquals(b))
        assertArrayEquals(data,CloudCipher.decrypt(a,key))
        a[a.lastIndex]=(a.last().toInt() xor 1).toByte()
        assertTrue(runCatching{CloudCipher.decrypt(a,key)}.isFailure)
        assertNotEquals(CloudCipher.derive(key,"aeri-cloud-id-v1"),CloudCipher.derive(key,"aeri-cloud-auth-v1"))
    }
    @Test fun interoperableWithPcFixture(){
        val key=ByteArray(32){it.toByte()}
        val blob=java.util.Base64.getDecoder().decode("QUVSMQABAgMEBQYHCAkKCzdtpG+kh65+rSzy/9CNGRnigTlpnJiXsalvcDsLqRMX+Q==")
        assertEquals("portable metadata",CloudCipher.decrypt(blob,key).toString(Charsets.UTF_8))
    }
}
