// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.webkit.WebSettings
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class EmbeddedPlayerTest {
    @Test fun visiblePlayerHasIsolatedSettingsAndSuppliesAppIdentity() {
        val runner=InstrumentationRegistry.getInstrumentation()
        val context=runner.targetContext
        runner.runOnMainSync {
            val player=youtubeView(context){}
            try {
                assertFalse(player.settings.allowFileAccess)
                assertFalse(player.settings.allowContentAccess)
                assertTrue(player.settings.mediaPlaybackRequiresUserGesture)
                assertEquals(WebSettings.MIXED_CONTENT_NEVER_ALLOW,player.settings.mixedContentMode)
                val probe=object:WebView(context){
                    var called=false
                    override fun loadUrl(url:String,additionalHttpHeaders:Map<String,String>) {
                        assertEquals("https://dev.byan.aeri/",additionalHttpHeaders["Referer"])
                        assertEquals("https://www.youtube.com/embed/Abc123-_xyz?playsinline=1&autoplay=0&start=42",url)
                        called=true
                    }
                }
                try {
                    probe.loadVideo(VideoLink("Abc123-_xyz",42))
                    assertTrue(probe.called)
                } finally { probe.destroy() }
            } finally { player.destroy() }
        }
    }
}
