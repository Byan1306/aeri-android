// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri
import org.junit.Test
import org.junit.Assert.*

class BridgeEndpointTest {
    @Test fun privateInterfacesOnly(){
        for(ip in listOf("10.1.2.3","172.16.0.1","172.31.255.254","192.168.1.5","100.64.0.1","100.127.255.254")){
            assertTrue(ip,BridgeEndpoint.privateIpv4(ip))
        }
        for(ip in listOf("0.0.0.0","127.0.0.1","8.8.8.8","172.32.0.1","100.128.0.1","192.168.01.2","192.168.2.256","localhost","::1")){
            assertFalse(ip,BridgeEndpoint.privateIpv4(ip))
        }
    }
    @Test fun oneOrTwoEndpoints(){
        val both=BridgeEndpoint.configured("https://192.168.1.5:28443","https://100.64.1.5:28443")
        assertEquals(listOf("LAN","Private VPN"),both.map{it.kind})
        assertEquals("Private VPN",BridgeEndpoint.configured("","https://100.64.1.5:28443").single().kind)
        assertTrue(runCatching{BridgeEndpoint.configured("","")}.isFailure)
    }
    @Test fun rejectPublicAndUnexpectedUrlParts(){
        for(url in listOf("https://8.8.8.8:28443","http://192.168.1.5:28443","https://192.168.1.5","https://192.168.1.5:28443/other","https://user@192.168.1.5:28443","https://192.168.1.5:28443?token=x","https://192.168.1.5:99999")){
            assertTrue(url,runCatching{BridgeEndpoint.parse("LAN",url)}.isFailure)
        }
    }
}
