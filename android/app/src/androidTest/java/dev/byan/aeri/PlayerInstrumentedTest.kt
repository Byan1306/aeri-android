// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.ComponentName
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PlayerInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun capture(screen: String) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        compose.waitForIdle()
        val shot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        try {
            File(output, "$screen.png").outputStream().use {
                check(shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { shot.recycle() }
    }

    @Test fun homeAndLibraryNavigation() {
        compose.onNodeWithText("Import music").assertIsDisplayed()
        capture("home")
        compose.onNodeWithText("Search").performClick()
        compose.onNodeWithText("Play link in Aeri").assertIsNotEnabled()
        capture("search")
        compose.onNode(hasSetTextAction()).assertIsDisplayed().performTextInput("https://youtu.be/Abc123-_xyz")
        compose.onNodeWithText("Play link in Aeri").assertIsEnabled()
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithText("Your library").assertIsDisplayed()
        capture("library")
    }

    @Test fun localAudioReachesReady() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val file=File(context.cacheDir,"instrumented-silence.wav")
        val rate=8000;val pcmBytes=rate*2
        val wav=ByteBuffer.allocate(44+pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray());wav.putInt(36+pcmBytes);wav.put("WAVEfmt ".toByteArray())
        wav.putInt(16);wav.putShort(1.toShort());wav.putShort(1.toShort());wav.putInt(rate);wav.putInt(rate*2)
        wav.putShort(2.toShort());wav.putShort(16.toShort());wav.put("data".toByteArray());wav.putInt(pcmBytes)
        file.writeBytes(wav.array())
        val future=MediaController.Builder(context,SessionToken(context,ComponentName(context,PlaybackService::class.java))).buildAsync()
        val controller=future.get(20,TimeUnit.SECONDS)
        val ready=CountDownLatch(1)
        val listener=object:Player.Listener{
            override fun onPlaybackStateChanged(state:Int){if(state==Player.STATE_READY)ready.countDown()}
        }
        try{
            instrumentation.runOnMainSync{
                controller.addListener(listener)
                controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                controller.prepare()
            }
            assertTrue("Media3 did not prepare local audio",ready.await(20,TimeUnit.SECONDS))
        }finally{
            instrumentation.runOnMainSync{controller.removeListener(listener);controller.stop();controller.clearMediaItems();MediaController.releaseFuture(future)}
            file.delete()
        }
    }
}
