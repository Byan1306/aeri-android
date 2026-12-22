// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class JamReconnectTest {
    private class Socket(val req: Request, val callbacks: WebSocketListener) : WebSocket {
        val sent=java.util.concurrent.CopyOnWriteArrayList<String>()
        override fun request() = req
        override fun queueSize() = 0L
        override fun send(text:String) = sent.add(text)
        override fun send(bytes:ByteString) = false
        override fun close(code:Int, reason:String?) = true
        override fun cancel() = Unit
        fun receive(text:String) = callbacks.onMessage(this,text)
        fun welcome() = receive("""{"t":"welcome","you":"me","host":"me","members":[],"control":false}""")
    }

    @Test fun droppedHostRejoinsAndPublishesFullState() {
        val attempts=LinkedBlockingQueue<Socket>()
        val factory=object: WebSocket.Factory {
            override fun newWebSocket(request:Request,listener:WebSocketListener):WebSocket =
                Socket(request,listener).also { attempts.add(it) }
        }
        val jam=JamClient("wss://example.invalid","ABC234","Test",true,factory)
        try {
            val first=attempts.remove()
            assertEquals("1",first.req.url.queryParameter("create"))
            first.welcome()
            jam.hostState(emptyList(),0,"",0,false,true)
            first.callbacks.onFailure(first,IOException(),null)
            assertFalse(jam.room.value.connected)
            val second=requireNotNull(attempts.poll(6,TimeUnit.SECONDS))
            assertEquals("0",second.req.url.queryParameter("create"))
            second.welcome()
            first.receive("""{"t":"ended"}""")
            assertTrue(jam.room.value.isHost)
            repeat(2) { jam.hostState(emptyList(),0,"",0,false,false) }
            // Identical paused ticks are suppressed. Seeking must still send a tick.
            jam.hostState(emptyList(),0,"",3000,false,false)
            assertEquals(listOf("state","tick"),second.sent.map{JSONObject(it).getString("t")}.filter{it!="ping"})
            val song=Song("local","test","artist","https://example.invalid/track",videoId="Abc123-_xyz")
            val request=JSONObject().put("from","a").put("name","Guest")
            val entries=List(2){jam.credit(jam.guestItem(song,request))}
            assertNotEquals(entries[0]?.id,entries[1]?.id)
            jam.hostState(listOf(song,song),0,song.videoId,0,false,true,entries)
            val state=second.sent.map(::JSONObject).last{it.getString("t")=="state"}
            assertEquals("Guest",state.getJSONObject("by").getString(song.videoId))
            assertEquals(2,JamWire.queue(state).size)
            second.receive("""{"t":"error","code":"rate"}""")
            assertTrue(jam.room.value.connected)
            second.receive("""{"t":"ended"}""")
            assertFalse(jam.room.value.connected)
        } finally {jam.close()}
    }

    @Test fun invalidAlignedEntriesAreRejected() {
        val packet=JSONObject("""{"queue":[{"id":"Abc123-_xyz"},{"id":"Abc123-_xyz"}],
            "entries":[{"id":"same","owner":"x"},{"id":"same","owner":"x"}]}""")
        assertTrue(runCatching{JamWire.queue(packet)}.isFailure)
    }
}
