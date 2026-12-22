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

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackEngineTest {
    @Test fun decodedTrackPlaysThroughMedia3() = playFixture(false)
    @Test fun desktopSourceReachesEndThroughMedia3() = playFixture(true)

    @Test fun desktopDashResolvesRelativeSegmentsAndDecodesAac() = playFixture(true, dash=true)

    private fun playFixture(source: Boolean, dash: Boolean = false) {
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
            val resolved=java.util.concurrent.ConcurrentLinkedQueue<String>()
            // Test-only 0.5s silent AAC. Regenerate with ffmpeg -f lavfi -i anullsrc=r=48000:cl=mono
            // -t 0.5 -c:a aac -b:a 32000 -f dash -seg_duration 1 sample.mpd, then Base64 the m4s files.
            val assets=instrumentation.context.assets
            val upstream=androidx.media3.datasource.DataSource.Factory {
                androidx.media3.datasource.ByteArrayDataSource { uri ->
                    resolved.add(uri.toString())
                    if(!dash) bytes else when(val name=uri.lastPathSegment) {
                        "sample.mpd" -> assets.open("dash/sample.mpd").use{it.readBytes()}
                        "init-stream0.m4s","chunk-stream0-00001.m4s" -> assets.open("dash/$name.b64").use {
                            android.util.Base64.decode(it.readBytes(),android.util.Base64.DEFAULT)
                        }
                        else -> throw java.io.IOException("Unexpected segment")
                    }
                }
            }
            val song=if(source) kotlinx.coroutines.runBlocking {
                val client=AeriSource(fetch={url->
                    org.json.JSONObject(when {
                        url.contains("/manifest.json")->"""{"id":"test","resources":["search","stream"]}"""
                        url.contains("/search?")->"""{"tracks":[{"title":"Aeri","artist":"Test","id":"test"}]}"""
                        url.contains("/stream/test?")->if(dash)
                            """{"url":"https://audio.example.org/path/sample.mpd","manifest":"dash"}"""
                            else """{"url":"https://audio.example.org/song.wav"}"""
                        else->error("Unexpected request")
                    })
                })
                val ticket=client.prepare(client.search("https://example.org","Aeri").single())
                check(SourcePlayback.enqueue(ticket))
                ticket.song
            } else MusicSearch.decode("test",false,data.toByteArray()).audio.single()
                .copy(offlineUri=android.net.Uri.fromFile(file).toString())
            instrumentation.runOnMainSync {
                val engine=ExoPlayer.Builder(context).setMediaSourceFactory(AeriMediaSources(context,upstream)).build()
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
            error.get()?.let { throw AssertionError("ExoPlayer failed",it) }
            instrumentation.runOnMainSync {
                assertEquals(if(source) song.id else "commons-42",player?.currentMediaItem?.mediaId)
                if(dash) {
                    assertEquals(setOf("sample.mpd","init-stream0.m4s","chunk-stream0-00001.m4s")
                        .map { "https://audio.example.org/path/$it" }.toSet(),resolved.toSet())
                } else if(source) assertEquals("https://audio.example.org/song.wav",resolved.peek())
                assertEquals(500L,requireNotNull(player).duration)
            }
        } finally {
            instrumentation.runOnMainSync {player?.release()}
            SourcePlayback.clear()
            file.delete()
        }
    }
}
