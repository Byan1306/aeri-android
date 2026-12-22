// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test

class PlaybackEngineTest {
    @Test fun decodedTrackPlaysThroughMedia3() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val file=File.createTempFile("aeri-test",".wav",context.cacheDir)
        // Half a second of mono PCM silence. Keep the test independent of network and codecs.
        val pcm=8000
        val bytes=ByteBuffer.allocate(44+pcm).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36+pcm).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm).array()
        file.writeBytes(bytes)
        val result=CountDownLatch(1)
        val error=AtomicReference<PlaybackException?>()
        val data="""{"query":{"pages":[{"pageid":42,"title":"File:Test.wav","imageinfo":[
            {"mime":"audio/wav","url":"https://upload.wikimedia.org/wikipedia/commons/a/ab/Test.wav",
            "extmetadata":{"LicenseShortName":{"value":"CC0"}}}]}]}}"""
        var player:ExoPlayer?=null
        try {
            val song=MusicSearch.decode("test",false,data.toByteArray()).audio.single()
                .copy(offlineUri=android.net.Uri.fromFile(file).toString())
            instrumentation.runOnMainSync {
                val engine=ExoPlayer.Builder(context).build()
                player=engine
                engine.addListener(object:Player.Listener {
                    override fun onPlayerError(e:PlaybackException){error.set(e);result.countDown()}
                    override fun onPlaybackStateChanged(state:Int){
                        if(state==Player.STATE_ENDED)result.countDown()
                    }
                })
                engine.setMediaItem(song.item())
                engine.prepare()
                engine.play()
            }
            assertTrue("ExoPlayer timed out",result.await(20,TimeUnit.SECONDS))
            assertNull(error.get())
            instrumentation.runOnMainSync {
                assertEquals("commons-42",player?.currentMediaItem?.mediaId)
                assertEquals(500L,requireNotNull(player).duration)
            }
        } finally {
            instrumentation.runOnMainSync {player?.release()}
            file.delete()
        }
    }
}
