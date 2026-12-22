// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.ComponentName
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** Opt-in network check. The add-on metadata is scripted. The public-domain
 * recording, HTTPS loader, media service, JNI and on-screen controls are real. */
class LivePlaybackTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    /** Real provider results, no desktop bridge, no fixture metadata. The long
     * track is sampled at multiple positions and near its actual end; the host
     * smoke script separately decodes both entire source files. */
    @Test fun liveSearchPlayPauseSeekAndAdvance() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("aeriLive") == "true")
        val runner=InstrumentationRegistry.getInstrumentation()
        val context=runner.targetContext
        val page=runBlocking { MusicSearch.search("piano",null,null) }
        assertTrue("Need two verified recordings",page.audio.size>=2)
        val tracks=page.audio.take(2)
        assertNotEquals(tracks[0].id,tracks[1].id)
        val future=MediaController.Builder(context,SessionToken(context,ComponentName(context,PlaybackService::class.java))).buildAsync()
        val controller=future.get(20,TimeUnit.SECONDS)
        fun onMain(action:()->Unit)=runner.runOnMainSync { action() }
        fun awaitState(description:String, timeoutMs:Long=30000, condition:()->Boolean) {
            val end=android.os.SystemClock.elapsedRealtime()+timeoutMs
            while(android.os.SystemClock.elapsedRealtime()<end){
                var ready=false
                onMain {
                    controller.playerError?.let { throw AssertionError("Playback failed: ${it.errorCodeName}",it) }
                    ready=condition()
                }
                if(ready)return
                Thread.sleep(100)
            }
            fail(description)
        }
        try {
            onMain {
                assertTrue(SourcePlayback.setRecordings(tracks))
                controller.shuffleModeEnabled=false
                controller.repeatMode=Player.REPEAT_MODE_OFF
                controller.setMediaItems(tracks.map{it.item()},0,0)
                controller.prepare();controller.play()
            }
            awaitState("First real track did not play") { controller.isPlaying && controller.duration>15000 && controller.currentPosition>1000 }
            onMain { controller.pause() }
            awaitState("Pause did not take effect") { !controller.isPlaying }
            var paused=0L
            onMain { paused=controller.currentPosition }
            Thread.sleep(1000)
            onMain { assertTrue(kotlin.math.abs(controller.currentPosition-paused)<300);controller.play() }
            awaitState("Resume did not advance") { controller.isPlaying && controller.currentPosition>paused+500 }
            onMain { controller.seekTo(10000) }
            awaitState("Forward seek failed") { controller.isPlaying && controller.currentPosition in 9500L..15000L }
            onMain { controller.seekTo(2000) }
            awaitState("Backward seek failed") { controller.isPlaying && controller.currentPosition in 1800L..7000L }
            // Explicitly put the activity in the background while the MediaSession
            // continues. This verifies service playback independent of the screen UI.
            runner.uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").close()
            var before=0L
            onMain { before=controller.currentPosition }
            awaitState("Background service did not advance") { controller.isPlaying && controller.currentPosition>before+1000 }
            onMain { controller.seekTo(controller.duration-1500) }
            awaitState("Queue did not advance to the second real recording",60000) {
                controller.currentMediaItem?.mediaId == tracks[1].id && controller.isPlaying && controller.currentPosition>1000
            }
            onMain { assertTrue(controller.duration>0) }
        } finally {
            onMain { controller.stop();controller.clearMediaItems();MediaController.releaseFuture(future);SourcePlayback.clear() }
            runner.uiAutomation.executeShellCommand("am start -n dev.byan.aeri/.MainActivity").close()
        }
    }

    @Test fun publicRecordingReachesAAudioThroughRodio() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("aeriLive") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val request = okhttp3.Request.Builder()
            .url("https://upload.wikimedia.org/wikipedia/commons/a/a5/F%C3%BCr-Elise-Audio-Sample-measures-1-4.ogg")
            .header("User-Agent", MusicSearch.USER_AGENT).build()
        val recording = runBlocking { MusicSearch.fetch(request, SourceHttp.client) }
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(recording)
            .joinToString("") { "%02x".format(it) }
        assertEquals("0f997fac6874623af136901d1581a054c340085d25fc088a72aa0c472f8bfadc", hash)
        assertTrue(NativeCore.loaded)
        val frames = NativeCore.nativePreview(app, recording)
        // Final granule position from this exact recording, also checked with FFmpeg.
        assertEquals("Unexpected AAudio frame count", 288047, frames)
    }

    @Test fun publicRecordingPlaysInAeriThroughTheService() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("aeriLive") == "true")
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        // https://commons.wikimedia.org/wiki/Special:Redirect/page/160946030
        val audio = "https://upload.wikimedia.org/wikipedia/commons/a/a5/F%C3%BCr-Elise-Audio-Sample-measures-1-4.ogg"
        val (first, ticket) = runBlocking {
            val source = AeriSource(fetch = { request ->
                when {
                    request.contains("/manifest.json") -> JSONObject("""{"id":"demo","resources":["search","stream"]}""")
                    request.contains("/search?") -> JSONObject("""{"tracks":[{"title":"Für Elise","artist":"Ludwig van Beethoven","id":160946030,"duration":6}]}""")
                    request.contains("/stream/160946030?") -> JSONObject().put("url",audio)
                    else -> error("Unexpected request")
                }
            })
            val hit = source.search("https://example.org", "Für Elise").single()
            source.prepare(hit) to source.prepare(hit)
        }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val controller = future.get(20, TimeUnit.SECONDS)
        val end = CountDownLatch(1)
        val started = CountDownLatch(1)
        val advanced = CountDownLatch(1)
        val failure = AtomicReference<PlaybackException?>()
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && item?.mediaId == ticket.song.id)
                    advanced.countDown()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) started.countDown()
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) end.countDown()
            }
            override fun onPlayerError(error: PlaybackException) {
                failure.set(error)
                end.countDown()
            }
        }
        try {
            runner.runOnMainSync {
                check(SourcePlayback.enqueue(first))
                check(SourcePlayback.enqueue(ticket, setOf(first.song.id)))
                controller.addListener(listener)
                controller.setMediaItems(listOf(first.song.item(), ticket.song.item()))
                controller.prepare()
                controller.play()
            }
            assertTrue("Playback timed out", end.await(60,TimeUnit.SECONDS))
            failure.get()?.let { throw AssertionError("Media3 failed with ${it.errorCodeName}",it) }
            assertEquals(0L,started.count)
            assertEquals("Expected automatic queue advance", 0L, advanced.count)
            runner.runOnMainSync {
                assertEquals(ticket.song.id,controller.currentMediaItem?.mediaId)
                assertTrue("Expected six seconds of audio", controller.currentPosition in 5700L..6500L)
            }
            compose.onNodeWithText("Für Elise").assertIsDisplayed()
        } finally {
            runner.runOnMainSync {
                controller.removeListener(listener)
                controller.stop()
                controller.clearMediaItems()
                MediaController.releaseFuture(future)
                SourcePlayback.clear()
            }
        }
    }
}
