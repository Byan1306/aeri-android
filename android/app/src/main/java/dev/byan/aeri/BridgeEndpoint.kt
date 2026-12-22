// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import java.net.URI
import java.net.URL

data class BridgeEndpoint(val kind: String, val url: URL) {
    companion object {
        /** Only explicit private IPv4 interfaces, including the shared VPN range. */
        fun privateIpv4(host: String): Boolean {
            val parts=host.split('.')
            if(parts.size!=4||parts.any{!it.matches(Regex("0|[1-9][0-9]{0,2}"))})return false
            val a=parts.map{it.toInt()}
            if(a.any{it !in 0..255})return false
            return a[0]==10 || (a[0]==172&&a[1] in 16..31) ||
                (a[0]==192&&a[1]==168) || (a[0]==100&&a[1] in 64..127)
        }
        fun parse(kind:String,address:String):BridgeEndpoint {
            val uri=URI(address.trim().trimEnd('/'))
            require(uri.scheme=="https"&&uri.host!=null&&privateIpv4(uri.host)&&
                uri.userInfo==null&&uri.rawPath.isNullOrEmpty()&&uri.rawQuery==null&&uri.rawFragment==null&&uri.port in 1..65535){
                "Use the private HTTPS IPv4 address and port printed by the PC bridge; do not use a public IP."
            }
            return BridgeEndpoint(kind,uri.toURL())
        }
        fun configured(local:String, vpn:String):List<BridgeEndpoint> {
            val endpoints=listOfNotNull(
                local.takeIf{it.isNotBlank()}?.let{parse("LAN",it)},
                vpn.takeIf{it.isNotBlank()}?.let{parse("Private VPN",it)}
            ).distinctBy{it.url.toExternalForm()}
            require(endpoints.isNotEmpty()){"Enter a LAN or private VPN address"}
            return endpoints
        }
    }
}
