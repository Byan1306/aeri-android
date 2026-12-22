// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JamInstrumentedTest {
    @Test fun upstreamCodeAndNativeCore(){
        assertTrue("CI APK must package native Rust core",NativeCore.loaded)
        assertEquals("ABC234",JamWire.normalize(" jmab-c234 "))
        assertNull(JamWire.normalize("ABC23O"))
        assertEquals(true,NativeCore.validCode("ABC234"))
        assertEquals(false,NativeCore.validCode("ABC23O"))
        assertEquals(true,NativeCore.counts(15000,30000))
        assertEquals(false,NativeCore.counts(14999,30000))
        assertEquals(true,NativeCore.validVideoId("abcdefghijk"))
        assertEquals(false,NativeCore.validVideoId("../invalid!"))
        assertEquals(1500L,NativeCore.tickPosition(1000,true,500))
    }
    @Test fun validatesMetadataAndClock(){
        val state=JSONObject("""{"queue":[{"id":"abcdefghijk","title":"Fixture","artists":[{"name":"Artist"}]}],"vid":"abcdefghijk","pos":1000,"playing":true,"ts":5000}""")
        assertEquals("Artist",JamWire.queue(state).single().artist)
        val tick=JamWire.tick(state,0,5500,100)
        assertEquals(1500L,tick.position)
        assertEquals(1700L,tick.target(300))
        assertTrue(runCatching{JamWire.queue(JSONObject("""{"queue":[{"id":"../file","title":"bad"}]}"""))}.isFailure)
    }
}
