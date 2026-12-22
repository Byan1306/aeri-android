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

class JamClient internal constructor(address:String,val code:String,name:String,create:Boolean,
                                     private val factory: WebSocket.Factory) {
    constructor(address:String,code:String,name:String,create:Boolean):this(address,code,name,create,client)
    val creating=create
    private var needsState=true
    private var lastSent:JamTick?=null
    private val sessionId=java.util.UUID.randomUUID().toString()

    // Keep attribution tied to this room, including repeated instances of one track.
    fun guestItem(song:Song, request:JSONObject):androidx.media3.common.MediaItem {
        val item=song.item()
        val extras=android.os.Bundle().apply {
            putString("jamSession",sessionId)
            putString("jamId",java.util.UUID.randomUUID().toString())
            putString("jamOwner",request.getString("from"))
            putString("jamName",request.optString("name").take(40))
        }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }
    fun credit(item:androidx.media3.common.MediaItem):JamCredit? {
        val data=item.mediaMetadata.extras?:return null
        if(data.getString("jamSession")!=sessionId)return null
        return JamCredit(data.getString("jamId")?:return null,
            data.getString("jamOwner")?:return null,data.getString("jamName").orEmpty())
    }
    private var deadline:Job?=null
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
        val attempt=factory.newWebSocket(Request.Builder().url(url).build(),object:WebSocketListener(){
            override fun onOpen(webSocket:WebSocket,response:Response) {
                synchronized(this@JamClient) {
                    if(closed || socket!==webSocket){webSocket.cancel();return}
                    lastRx=android.os.SystemClock.elapsedRealtime()
                    heartbeat?.cancel()
                    heartbeat=scope.launch {
                        while(isActive) {
                            delay(25000)
                            if(closed || socket!==webSocket)break
                            if(android.os.SystemClock.elapsedRealtime()-lastRx>60000 || !webSocket.send("ping")){
                                disconnected(webSocket)
                                webSocket.cancel()
                                break
                            }
                        }
                    }
                }
            }
            override fun onMessage(webSocket:WebSocket,text:String) {
                synchronized(this@JamClient) {
                    if(closed || socket!==webSocket || text.length>256*1024)return
                    if(text!="pong") {
                        try { receive(webSocket,JSONObject(text)) } catch(_:Exception){return}
                    }
                    lastRx=android.os.SystemClock.elapsedRealtime()
                }
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){
                disconnected(webSocket)
            }
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String){webSocket.close(code,reason)}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){
                disconnected(webSocket)
            }
        })
        socket=attempt
        deadline=scope.launch {
            delay(20000)
            synchronized(this@JamClient) {
                if(socket===attempt && !room.value.connected && !closed){
                    disconnected(attempt)
                    attempt.cancel()
                }
            }
        }
    }
    @Synchronized private fun disconnected(ws:WebSocket){
        if(closed||socket!==ws)return
        deadline?.cancel()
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
        val type=v.optString("t")
        if(!old.connected && type!="welcome" && type!="error" && type!="ended")return
        when(type){
            "welcome"->{
                require(!old.connected && v.getString("you").isNotBlank() && v.getString("host").isNotBlank())
                offset=(v.optLong("now",System.currentTimeMillis())-System.currentTimeMillis()).coerceIn(-86_400_000L,86_400_000L)
                val state=v.optJSONObject("state");val tick=v.optJSONObject("tick")
                room.value=JamRoom(true,v.getString("you"),v.getString("host"),members(v),v.optBoolean("control"),v.optBoolean("queue",true),
                    state?.let(JamWire::queue)?:emptyList(),(tick?:state)?.let{JamWire.tick(it,offset)},"Connected")
                deadline?.cancel()
                retries=0;bestRtt=Long.MAX_VALUE;needsState=true
                scope.launch{repeat(5){if(socket!==ws)return@launch;ws.send(JSONObject().put("t","ping").put("c",System.currentTimeMillis()).toString());delay(200)}}
            }
            "members"->{
                if(old.host!=v.getString("host"))needsState=true
                room.value=old.copy(host=v.getString("host"),members=members(v))
            }
            "control"->room.value=old.copy(control=v.optBoolean("on"),allowQueue=v.optBoolean("queue",true))
            "state"->room.value=old.copy(tracks=JamWire.queue(v),tick=JamWire.tick(v,offset))
            "tick"->room.value=old.copy(tick=JamWire.tick(v,offset))
            "pong"->{
                val now=System.currentTimeMillis();val sent=v.optLong("c",now);val rtt=now-sent
                if(rtt in 0..5000&&rtt<bestRtt){bestRtt=rtt;offset=(v.optLong("s",now)-(sent+rtt/2)).coerceIn(-86_400_000L,86_400_000L)}
            }
            "req"->if(old.isHost) {
                val from=v.getString("from")
                require(from.length in 1..128)
                requests.tryEmit(v.getJSONObject("cmd").put("from",from).put("name",v.optString("name").take(40)))
            }
            "error"->{
                val reason=v.optString("code").take(40)
                if(reason in listOf("rate","denied") || (reason=="bad" && old.connected))room.value=old.copy(status="Request refused: $reason")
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
    fun add(song:Song,next:Boolean=false):Boolean=room.value.allowQueue&&DesktopCatalog.validId(song.videoId)&&send(JSONObject().put("t","req")
        .put("cmd",JSONObject().put("k",if(next)"next" else "add").put("track",JamWire.track(song))))
    @Synchronized fun hostControl(control:Boolean,queue:Boolean){
        if(room.value.isHost&&send(JSONObject().put("t","control").put("on",control).put("queue",queue)))
            room.value=room.value.copy(control=control,allowQueue=queue)
    }
    @Synchronized fun hostState(tracks:List<Song>,index:Int,id:String,pos:Long,playing:Boolean,full:Boolean,
                                credits:List<JamCredit?> = List(tracks.size){null}){
        if(!room.value.isHost)return
        val snapshot=full||needsState
        val now=android.os.SystemClock.elapsedRealtime()
        val previous=lastSent
        if(!snapshot && previous!=null && previous.id==id && previous.playing==playing &&
            kotlin.math.abs(previous.target(now)-pos)<1500 && (!playing || now-previous.received<15000))return
        val message=JSONObject().put("t",if(snapshot)"state" else "tick").put("vid",id)
            .put("pos",pos.coerceIn(0,86_400_000)).put("playing",playing)
        if(snapshot) {
            message.put("queue",JSONArray(tracks.map(JamWire::track))).put("index",index.coerceAtLeast(0))
            JamWire.credits(message,tracks,credits)
        }
        needsState=!send(message)
        if(!needsState)lastSent=JamTick(id,pos,playing,now)
    }
    @Synchronized fun close(end:Boolean=false){
        if(closed)return
        if(end&&room.value.isHost)send(JSONObject().put("t","end"))
        else if(room.value.connected)send(JSONObject().put("t","bye"))
        room.value=room.value.copy(connected=false,status="Left Jam")
        closed=true;reconnect?.cancel();heartbeat?.cancel();socket?.close(1000,"leaving");scope.cancel()
    }
    companion object {
        private val client=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
            .readTimeout(0,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    }
}
