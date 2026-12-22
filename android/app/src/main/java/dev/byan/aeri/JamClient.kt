// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

class JamClient(address:String,val code:String,name:String,create:Boolean) {
    private val endpoint=URI(address.trim().trimEnd('/')).also{
        require(it.scheme=="wss"&&!it.host.isNullOrBlank()&&it.userInfo==null&&it.rawPath.isNullOrEmpty()&&it.rawQuery==null&&it.rawFragment==null){"Use a WSS Jam relay"}
    }.toString()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    val room=MutableStateFlow(JamRoom())
    val requests=MutableSharedFlow<JSONObject>(extraBufferCapacity=32)
    @Volatile private var offset=0L
    private var bestRtt=Long.MAX_VALUE
    @Volatile private var lastRx=android.os.SystemClock.elapsedRealtime()
    @Volatile private var closed=false
    @Volatile private var socket:WebSocket?=null
    private var retries=0
    private var heartbeat:Job?=null
    private var reconnect:Job?=null
    private val encodedName=URLEncoder.encode(name.trim(),"UTF-8")
    init{
        require(JamWire.normalize(code)==code&&name.trim().length in 1..40){"Invalid Jam code or name"}
        connect(create)
    }
    @Synchronized private fun connect(create:Boolean){
        if(closed)return
        val url="$endpoint/jam/$code?create=${if(create)1 else 0}&name=$encodedName&v=1"
        socket=client.newWebSocket(Request.Builder().url(url).build(),object:WebSocketListener(){
            override fun onOpen(webSocket:WebSocket,response:Response){
                lastRx=android.os.SystemClock.elapsedRealtime()
                heartbeat?.cancel()
                heartbeat=scope.launch{
                    while(isActive&&!closed){
                        delay(25000)
                        if(android.os.SystemClock.elapsedRealtime()-lastRx>60000){webSocket.cancel();break}
                        webSocket.send("ping")
                    }
                }
            }
            override fun onMessage(webSocket:WebSocket,text:String){
                lastRx=android.os.SystemClock.elapsedRealtime()
                if(closed||socket!==webSocket||text=="pong"||text.length>256*1024)return
                runCatching{receive(webSocket,JSONObject(text))}
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){
                disconnected(webSocket)
            }
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String){webSocket.close(code,reason)}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){
                disconnected(webSocket)
            }
        })
    }
    @Synchronized private fun disconnected(ws:WebSocket){
        if(closed||socket!==ws)return
        socket=null
        heartbeat?.cancel()
        room.value=room.value.copy(connected=false,status="Jam reconnecting")
        if(retries>=6){room.value=room.value.copy(status="Jam disconnected. Rejoin to reconnect.");return}
        val wait=(1000L shl retries++).coerceAtMost(30000L)
        reconnect=scope.launch{delay(wait);connect(false)}
    }
    private fun members(value:JSONObject):List<String>{
        val a=value.optJSONArray("members")?:JSONArray()
        return List(minOf(a.length(),64)){a.optJSONObject(it)?.optString("name").orEmpty().take(40)}
    }
    private fun receive(ws:WebSocket,v:JSONObject){
        val old=room.value
        when(v.optString("t")){
            "welcome"->{
                retries=0;bestRtt=Long.MAX_VALUE
                offset=(v.optLong("now",System.currentTimeMillis())-System.currentTimeMillis()).coerceIn(-86_400_000L,86_400_000L)
                val state=v.optJSONObject("state");val tick=v.optJSONObject("tick")
                room.value=JamRoom(true,v.getString("you"),v.getString("host"),members(v),v.optBoolean("control"),v.optBoolean("queue",true),
                    state?.let(JamWire::queue)?:emptyList(),(tick?:state)?.let{JamWire.tick(it,offset)},"Connected")
                scope.launch{repeat(5){ws.send(JSONObject().put("t","ping").put("c",System.currentTimeMillis()).toString());delay(200)}}
            }
            "members"->room.value=old.copy(host=v.optString("host"),members=members(v))
            "control"->room.value=old.copy(control=v.optBoolean("on"),allowQueue=v.optBoolean("queue",true))
            "state"->room.value=old.copy(tracks=JamWire.queue(v),tick=JamWire.tick(v,offset))
            "tick"->room.value=old.copy(tick=JamWire.tick(v,offset))
            "pong"->{
                val now=System.currentTimeMillis();val sent=v.optLong("c",now);val rtt=now-sent
                if(rtt in 0..5000&&rtt<bestRtt){bestRtt=rtt;offset=(v.optLong("s",now)-(sent+rtt/2)).coerceIn(-86_400_000L,86_400_000L)}
            }
            "req"->if(old.isHost)v.optJSONObject("cmd")?.let{requests.tryEmit(it)}
            "error"->{
                val reason=v.optString("code").take(40)
                if(reason in listOf("rate","denied"))room.value=old.copy(status="Request refused: $reason")
                else{room.value=old.copy(connected=false,status="Jam refused: $reason");closed=true;ws.close(1000,"refused");scope.cancel()}
            }
            "ended"->{room.value=old.copy(connected=false,status="Host ended the Jam");closed=true;ws.close(1000,"ended");scope.cancel()}
        }
    }
    private fun send(v:JSONObject):Boolean=room.value.connected&&!closed&&(socket?.send(v.toString())==true)
    fun request(kind:String,value:Long?=null):Boolean{
        if(!room.value.control||kind !in listOf("toggle","skip","prev","seek","jump"))return false
        val cmd=JSONObject().put("k",kind)
        if(kind=="seek")cmd.put("pos",(value?:0).coerceIn(0,86_400_000))
        if(kind=="jump")cmd.put("index",(value?:0).coerceIn(0,199))
        return send(JSONObject().put("t","req").put("cmd",cmd))
    }
    fun add(song:Song):Boolean=room.value.allowQueue&&DesktopCatalog.validId(song.videoId)&&send(JSONObject().put("t","req")
        .put("cmd",JSONObject().put("k","add").put("track",JamWire.track(song))))
    fun hostControl(control:Boolean,queue:Boolean){
        if(room.value.isHost&&send(JSONObject().put("t","control").put("on",control).put("queue",queue)))
            room.value=room.value.copy(control=control,allowQueue=queue)
    }
    fun hostState(tracks:List<Song>,index:Int,id:String,pos:Long,playing:Boolean,full:Boolean){
        if(!room.value.isHost)return
        val message=JSONObject().put("t",if(full)"state" else "tick").put("vid",id)
            .put("pos",pos.coerceIn(0,86_400_000)).put("playing",playing)
        if(full)message.put("queue",JSONArray(tracks.map(JamWire::track))).put("index",index.coerceAtLeast(0))
            .put("by",JSONObject()).put("owner",JSONObject()).put("guest_waiting",5)
        send(message)
    }
    @Synchronized fun close(end:Boolean=false){
        if(closed)return
        if(end&&room.value.isHost)send(JSONObject().put("t","end"))
        else if(room.value.connected)send(JSONObject().put("t","bye"))
        closed=true;reconnect?.cancel();heartbeat?.cancel();socket?.close(1000,"leaving");scope.cancel()
    }
    companion object {
        private val client=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
            .readTimeout(0,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    }
}
