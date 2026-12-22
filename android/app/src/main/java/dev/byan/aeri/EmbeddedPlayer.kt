// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

/** Only an official, visible embed receives YouTube video IDs. No JS bridge,
 * cookie extraction, media interception, autoplay or hidden playback. */
@SuppressLint("SetJavaScriptEnabled")
internal fun youtubeView(context:android.content.Context, onError:()->Unit):WebView =
    WebView(context).apply {
        settings.apply {
            allowFileAccess=false
            allowContentAccess=false
            mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture=true
            domStorageEnabled=true
            javaScriptEnabled=true
        }
        webChromeClient=WebChromeClient()
        webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView, request:WebResourceRequest):Boolean {
                // Never launch another application from a navigation.
                return request.isForMainFrame && request.url.scheme!="https"
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){
                if(request.isForMainFrame)onError()
            }
        }
    }

internal fun WebView.loadVideo(link:VideoLink) {
    loadUrl(link.embeddedUrl,mapOf("Referer" to "https://${context.packageName.lowercase()}/"))
}

@Composable
internal fun EmbeddedPlayer(link:VideoLink, close:()->Unit) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var error by remember(link){mutableStateOf(false)}
    var retry by remember(link){mutableIntStateOf(0)}
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxWidth()){
            Column {
                Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(horizontal=12.dp)){
                    Text("YouTube",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    TextButton(onClick={error=false;retry++}){Text("Reload")}
                    TextButton(onClick=close){Text("Close")}
                }
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f,fill=false),contentAlignment=Alignment.Center){
                    when {
                        maxWidth<200.dp || maxHeight<200.dp -> Text("Enlarge this window to play the video.")
                        state!=Lifecycle.State.RESUMED -> Text("Playback is paused.")
                        error -> Text("The player could not load. Check your connection and reload.",Modifier.padding(16.dp))
                        else -> key(link,retry){
                            AndroidView(
                                modifier=Modifier.fillMaxWidth().height((maxWidth*9f/16f).coerceIn(200.dp,maxHeight)),
                                factory={ context -> youtubeView(context){error=true}.apply{loadVideo(link)} },
                                onRelease={view-> view.stopLoading();view.onPause();view.destroy()},
                                update={}
                            )
                        }
                    }
                }
            }
        }
    }
}
