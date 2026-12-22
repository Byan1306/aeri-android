// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.ComponentName
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private fun time(ms:Long): String = "%d:%02d".format(ms.coerceAtLeast(0)/60000,ms.coerceAtLeast(0)/1000%60)

class MainActivity : ComponentActivity() {
    private var controller by mutableStateOf<MediaController?>(null)
    private var connectionError by mutableStateOf(false)
    private val future by lazy {
        MediaController.Builder(this, SessionToken(this,ComponentName(this,PlaybackService::class.java))).buildAsync()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        future.addListener({ runCatching { future.get() }.onSuccess { controller=it }.onFailure { connectionError=true } },ContextCompat.getMainExecutor(this))
        setContent { Aeri(controller,connectionError) }
    }
    override fun onDestroy() { MediaController.releaseFuture(future); super.onDestroy() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Aeri(player: MediaController?, connectionError:Boolean) {
    val context=LocalContext.current
    val library=remember { Library(context) }
    var songs by remember { mutableStateOf(library.songs()) }
    var playlists by remember { mutableStateOf(library.playlists()) }
    var tab by remember { mutableIntStateOf(0) }
    var libraryTab by remember { mutableIntStateOf(0) }
    var homeCategory by remember { mutableStateOf("For you") }
    var full by remember { mutableStateOf(false) }
    var panel by remember { mutableIntStateOf(0) }
    var listId by remember { mutableStateOf<String?>(null) }
    var online by remember { mutableStateOf<MusicSearch.Page?>(null) }
    var sourceAddress by remember { mutableStateOf("") }
    var youtubeKey by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var searchCategory by remember { mutableStateOf("Songs") }
    var dialog by remember { mutableStateOf("") }
    var editSong by remember { mutableStateOf<Song?>(null) }
    var lyricTarget by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var desktop by remember { mutableStateOf<DesktopClient?>(null) }
    var desktopState by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var desktopError by remember { mutableStateOf("") }
    var followDesktop by remember { mutableStateOf(false) }
    var desktopAddress by remember { mutableStateOf("") }
    var desktopVpnAddress by remember { mutableStateOf("") }
    var desktopRoute by remember { mutableStateOf("") }
    var autoSync by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf("") }
    val lifecycleOwner=LocalLifecycleOwner.current
    var desktopFingerprint by remember { mutableStateOf("") }
    var desktopToken by remember { mutableStateOf("") }
    var catalogUrl by remember { mutableStateOf("") }
    var desktopResults by remember { mutableStateOf<List<DesktopTrack>>(emptyList()) }
    var desktopQuery by remember { mutableStateOf("") }
    var syncBusy by remember { mutableStateOf(false) }
    var jam by remember { mutableStateOf<JamClient?>(null) }
    var jamAddress by remember { mutableStateOf("wss://jam.aerimusic.app") }
    var jamName by remember { mutableStateOf("") }
    var jamCode by remember { mutableStateOf("") }
    val emptyJam=remember{ kotlinx.coroutines.flow.MutableStateFlow(JamRoom(status="Not connected")) }
    val jamRoom by (jam?.room?:emptyJam).collectAsState()
    val cloudCredentials=remember{CloudCredentials(context)}
    val savedCloud=remember{runCatching{cloudCredentials.restore()}.getOrNull()}
    var cloud by remember { mutableStateOf(savedCloud?.let{runCatching{CloudLibrary(it.address,it.key,context.filesDir)}.getOrNull()}) }
    var cloudAddress by remember { mutableStateOf(savedCloud?.address?:context.getString(dev.byan.aeri.R.string.cloud_server_url)) }
    var cloudKey by remember { mutableStateOf("") }
    var showCloudKey by remember { mutableStateOf(false) }
    var cloudAuto by remember { mutableStateOf(savedCloud?.automatic==true) }
    var cloudBusy by remember { mutableStateOf(false) }
    var cloudStatus by remember { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    val prefs=remember { context.getSharedPreferences("appearance",0) }
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].toLanguageTag()
    val appearance = remember(locale) { DesktopAppearance(locale) }
    var themeId by remember { mutableStateOf(prefs.getString("themeId", "aeri") ?: "aeri") }
    val theme = remember(appearance, themeId) { appearance.selected(themeId) }
    val typography = remember(theme) { desktopTypography(context.assets, theme.optString("font")) }
    val icons = remember { FontFamily(Font("lucide.ttf",context.assets)) }
    val accent = theme.color("accent", 0xffff3048)
    val Night = theme.color("base", 0xff0c0a0e)
    val Soft = theme.color("dim", 0xffb2acba)
    val panelColor = theme.color("menu", 0xff26222a)
    val mainText = theme.color("text", 0xfff2f0f5)
    val cardRadius = theme.optDouble("radius",8.0).toFloat().dp
    val navigation = listOf(
        appearance.label("settings-home","Home"),
        appearance.label("settings-search","Explore"),
        appearance.label("nav-library","Library"),
        "Jam",
        appearance.label("settings-title","Settings")
    )
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0) }
    var duration by remember { mutableLongStateOf(0) }
    var currentId by remember { mutableStateOf<String?>(null) }
    var queue by remember { mutableStateOf<List<String>>(emptyList()) }
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loopA by remember { mutableLongStateOf(-1) }
    var loopB by remember { mutableLongStateOf(-1) }
    var eqName by remember { mutableStateOf(EqSettings.read(context).first) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    val current=songs.find{it.id==currentId}?:SourcePlayback.song(currentId)
    LaunchedEffect(currentId){loopA=-1;loopB=-1}
    fun effect(command:String,args:Bundle,onSuccess:()->Unit){
        val p=player?:return
        val future=p.sendCustomCommand(androidx.media3.session.SessionCommand(command,Bundle.EMPTY),args)
        future.addListener({
            runCatching{future.get()}.onSuccess{if(it.resultCode==androidx.media3.session.SessionResult.RESULT_SUCCESS)onSuccess() else message="Audio effect unavailable on this device"}
                .onFailure{message="Playback service rejected the setting"}
        },ContextCompat.getMainExecutor(context))
    }
    fun save() = library.save(songs,playlists)
    fun update(s:Song) { songs=songs.map{if(it.id==s.id)s else it};save() }
    fun loadCatalog(){
        val address=catalogUrl.trim()
        scope.launch {
            busy=true
            try {
                val loaded=withContext(Dispatchers.IO){Catalog.fetch(address)}
                val existing=songs.associateBy{it.uri}
                songs=(songs+loaded.map{r->existing[r.uri]?.let{l->r.copy(id=l.id,favorite=l.favorite,plays=l.plays,recent=l.recent,offlineUri=l.offlineUri,lyrics=r.lyrics.ifBlank{l.lyrics})}?:r}).associateBy{it.uri}.values.toList()
                save();message="Catalog loaded · ${loaded.size} tracks"
            } catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=e.message?:"Catalog unavailable"}
            finally{busy=false}
        }
    }
    fun searchOnline(more:Boolean=false) {
        val old=online
        val query=if(more)old?.query?:return else search.trim()
        if(query.length !in 1..200 || busy)return
        val key=youtubeKey.trim().takeIf { it.isNotEmpty() } ?: return
        val cursor=if(more)old?.next?:return else null
        scope.launch {
            busy=true
            try {
                val page=MusicSearch.search(query,key,cursor)
                online=page
                if(page.audio.isEmpty()&&page.videos.isEmpty())message="No eligible results on this page"
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:MusicSearch.HttpError){message="Search failed (HTTP ${e.status})"}
            catch(_:Exception){message="Unable to load music. Check your connection and provider settings."}
            finally{busy=false}
        }
    }
    fun searchDesktop(){
        val client=desktop
        if(client==null){message="Pair the PC bridge in Settings first";return}
        val query=search.trim()
        if(query.length !in 1..200){message="Enter a search query";return}
        scope.launch{
            busy=true
            try{
                val result=withContext(Dispatchers.IO){client.searchCatalog(query)}
                if(desktop===client){desktopResults=result;desktopQuery=query;if(result.isEmpty())message="No desktop catalog matches"}
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message="PC catalog unavailable. Enable catalog access on the matching desktop build."}
            finally{busy=false}
        }
    }
    fun queueDesktop(track:DesktopTrack,next:Boolean=false){
        val client=desktop?:return
        scope.launch{
            try{withContext(Dispatchers.IO){client.enqueueOnPC(track.id,next)};message="Queue request sent to Aeri PC"}
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=e.message?:"PC queue request failed"}
        }
    }
    suspend fun syncLibrary(notify:Boolean=true){
        val client=desktop?:return
        if(syncBusy)return
        syncBusy=true
        try{
            val remote=withContext(Dispatchers.IO){client.library()}
            if(desktop!==client)return
            val revision=remote.getInt("revision")
            val remoteLibrary=remote.getJSONObject("library")
            val snapshot=PortableLibrary.merge(LibrarySnapshot(songs,playlists),PortableLibrary.decode(remoteLibrary))
            val outgoing=PortableLibrary.encode(snapshot.songs,snapshot.playlists)
            if(outgoing.toString()!=remoteLibrary.toString()){
                withContext(Dispatchers.IO){client.saveLibrary(revision,outgoing)}
            }
            if(desktop!==client)return
            // Preserve changes made while the network request was running.
            val merged=PortableLibrary.merge(LibrarySnapshot(songs,playlists),snapshot)
            songs=merged.songs;playlists=merged.playlists;save()
            desktopRoute=client.activeRoute
            syncStatus="Synced · "+java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date())
            if(notify)message="Portable library synced to PC bridge"
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:Exception){
            if(desktop===client){syncStatus=e.message?:"Library sync failed";if(notify)message=syncStatus}
        }
        finally{syncBusy=false}
    }
    fun connectJam(create:Boolean){
        val code=if(create)JamWire.newCode()else JamWire.normalize(jamCode)
        if(code==null){message="Invalid Jam code";return}
        runCatching{JamClient(jamAddress,code,jamName,create)}.onSuccess{
            jam?.close();followDesktop=false;jam=it;jamCode=code;dialog=""
        }.onFailure{message=it.message?:"Cannot join Jam"}
    }
    val songsById by remember { derivedStateOf { songs.associateBy{it.id} } }
    fun hostTracks(p:MediaController):List<Pair<Int,Song>> {
        val start=(p.currentMediaItemIndex-20).coerceAtLeast(0)
        val end=minOf(p.mediaItemCount,p.currentMediaItemIndex+100)
        return (start until end).mapNotNull { index->
            val track=songsById[p.getMediaItemAt(index).mediaId]
            track?.takeIf{DesktopCatalog.validId(it.videoId)}?.let{index to it}
        }
    }
    DisposableEffect(jam){
        val connection=jam
        onDispose{connection?.close()}
    }
    LaunchedEffect(jam,player,lifecycleOwner){
        val connection=jam?:return@LaunchedEffect
        val p=player?:return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            try{
                connection.room.collect{room->
                    if(room.isHost || (room.you.isNotEmpty()&&room.you==room.host&&!room.connected) || (room.you.isEmpty()&&connection.creating))return@collect
                    if(!room.connected){p.pause();return@collect}
                    val tick=room.tick?:return@collect
                    val song=songs.find{it.videoId==tick.id&&DesktopCatalog.validId(it.videoId)}
                    if(song==null){p.pause();return@collect}
                    val target=tick.target()
                    if(p.currentMediaItem?.mediaId!=song.id){p.setMediaItem(song.item(),target);p.prepare()}
                    else if(kotlin.math.abs(p.currentPosition-target)>2500)p.seekTo(target)
                    p.setPlaybackSpeed(1f)
                    if(tick.playing)p.play()else p.pause()
                }
            }finally{if(!connection.room.value.isHost)runCatching{p.pause()}}
        }
    }
    LaunchedEffect(jam,player,lifecycleOwner){
        val conn=jam?:return@LaunchedEffect
        val p=player?:return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            var previous=""
            try{
                while(true){
                    if(conn.room.value.isHost){
                        val list=hostTracks(p)
                        val i=list.indexOfFirst{it.first==p.currentMediaItemIndex}
                        val current=list.getOrNull(i)?.second
                        val tracks=if(current==null)emptyList()else list.map{it.second}
                        val vid=current?.videoId.orEmpty()
                        val playingNow=current!=null&&p.isPlaying
                        val credits=if(current==null)emptyList() else list.map{conn.credit(p.getMediaItemAt(it.first))}
                        val signature=tracks.joinToString(","){it.videoId}+"|$i|$vid|$playingNow|${credits.hashCode()}"
                        conn.hostState(tracks,i,vid,if(current==null)0 else p.currentPosition,playingNow,signature!=previous,credits)
                        previous=signature
                    }else previous=""
                    delay(2000)
                }
            }finally{
                if(conn.room.value.isHost)runCatching{
                    p.pause()
                    val list=hostTracks(p);val i=list.indexOfFirst{it.first==p.currentMediaItemIndex}
                    val current=list.getOrNull(i)?.second
                    conn.hostState(if(current==null)emptyList()else list.map{it.second},i,current?.videoId.orEmpty(),p.currentPosition,false,true,
                        if(current==null)emptyList()else list.map{conn.credit(p.getMediaItemAt(it.first))})
                }
            }
        }
    }
    LaunchedEffect(jam,player,lifecycleOwner){
        val conn=jam?:return@LaunchedEffect
        val p=player?:return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            conn.requests.collect{cmd->
                val room=conn.room.value
                if(!room.isHost)return@collect
                val kind=cmd.optString("k")
                if(kind in listOf("add","next")){
                    if(!room.allowQueue)return@collect
                    val song=songs.find{it.videoId==cmd.optJSONObject("track")?.optString("id")&&DesktopCatalog.validId(it.videoId)}
                    if(song==null){message="Jam request unavailable in your authorized library";return@collect}
                    val start=(p.currentMediaItemIndex+1).coerceIn(0,p.mediaItemCount)
                    val owner=cmd.getString("from")
                    val waiting=(start until p.mediaItemCount).asSequence()
                        .mapNotNull{conn.credit(p.getMediaItemAt(it))}
                        .filter{it.owner==owner}.take(5).count()
                    if(waiting>=5)return@collect
                    val item=conn.guestItem(song,cmd)
                    var at=start
                    if(kind=="add")while(at<p.mediaItemCount && conn.credit(p.getMediaItemAt(at))!=null)at++
                    p.addMediaItem(at,item)
                    if(p.mediaItemCount==1){p.prepare();p.play()}
                }else if(room.control)when(kind){
                    "toggle"->if(p.isPlaying)p.pause()else p.play()
                    "skip"->p.seekToNextMediaItem()
                    "prev"->p.seekToPreviousMediaItem()
                    "seek"->p.seekTo(cmd.optLong("pos").coerceIn(0L,p.duration.takeIf{it>0}?:86_400_000L))
                    "jump"->hostTracks(p).getOrNull(cmd.optInt("index",-1))?.let{p.seekTo(it.first,0)}
                    else->Unit
                }
            }
        }
    }
    suspend fun syncCloud(notify:Boolean=true){
        val client=cloud?:return
        if(cloudBusy)return
        cloudBusy=true
        try{
            val snapshot=LibrarySnapshot(songs,playlists)
            val (base,result)=withContext(Dispatchers.IO){
                PortableLibrary.decode(PortableLibrary.encode(snapshot.songs,snapshot.playlists)) to client.sync(snapshot)
            }
            if(cloud!==client)return
            val merged=CloudMerge.reconcile(base,LibrarySnapshot(songs,playlists),result)
            if(songs!=merged.songs || playlists!=merged.playlists){
                songs=merged.songs;playlists=merged.playlists;save()
            }
            withContext(Dispatchers.IO){client.confirm(result)}
            cloudStatus="Encrypted cloud library synced"
            if(notify)message=cloudStatus
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(e:Exception){if(cloud===client){cloudStatus=e.message?:"Cloud sync failed";if(notify)message=cloudStatus}}
        finally{cloudBusy=false}
    }
    fun play(track:Song, from:List<Song> = songs){
        val p=player?:return
        followDesktop=false
        val tracks=if(from.any{it.id==track.id})from else listOf(track)
        p.setMediaItems(tracks.map{it.item()},tracks.indexOfFirst{it.id==track.id},0)
        p.prepare();p.play()
    }
    fun playMatch(link:VideoLink){
        val controller=player
        if(controller==null){message="Playback service is connecting";return}
        if(jam!=null && !jamRoom.isHost){message="Leave Jam before starting separate playback";return}
        val local=link.authorized(songs)
        followDesktop=false
        if(local!=null){
            controller.setMediaItem(local.item(),link.seconds*1000L)
            controller.prepare()
            controller.play()
        }else{
            message="No authorized audio in your library matches this link"
        }
    }
    DisposableEffect(player) {
        fun refresh() {
            if(player!=null){
                currentId=player.currentMediaItem?.mediaId
                playing=player.isPlaying
                position=player.currentPosition.coerceAtLeast(0)
                duration=player.duration.takeUnless{it==C.TIME_UNSET}?.coerceAtLeast(0)?:0
                queue=List(player.mediaItemCount){player.getMediaItemAt(it).mediaId}
                shuffle=player.shuffleModeEnabled;repeat=player.repeatMode;speed=player.playbackParameters.speed
                player.playerError?.let{message=if(SourcePlayback.song(currentId)!=null)"Source playback failed. Try searching again." else it.message?:"Playback failed"}
            }
        }
        val listener=object:Player.Listener {
            override fun onEvents(p:Player,events:Player.Events){refresh()}
        }
        player?.addListener(listener);refresh()
        onDispose {player?.removeListener(listener)}
    }
    LaunchedEffect(currentId,full,panel){
        if(full&&panel==1){
            val track=songs.find{it.id==currentId}
            if(track!=null&&track.lyrics.isBlank()&&Catalog.https(track.lyricsUrl)){
                try{
                    val fetched=withContext(Dispatchers.IO){Catalog.lyrics(track.lyricsUrl)}
                    songs.find{it.id==track.id}?.takeIf{it.lyrics.isBlank()}?.let{update(it.copy(lyrics=fetched))}
                }catch(e:kotlinx.coroutines.CancellationException){throw e}
                catch(e:Exception){message=e.message?:"Provider lyrics unavailable"}
            }
        }
    }
    LaunchedEffect(player,playing,full,panel,lifecycleOwner) {
        val active=player?:return@LaunchedEffect
        if(!playing)return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while(true){
                position=active.currentPosition.coerceAtLeast(0)
                duration=active.duration.takeUnless{it==C.TIME_UNSET}?.coerceAtLeast(0)?:0
                delay(when { !full->1000L; panel==1->100L; else->250L })
            }
        }
    }
    DisposableEffect(library){
        val observer=library.observe{songs=library.songs();playlists=library.playlists()}
        onDispose{library.unobserve(observer)}
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){ uris ->
        if(uris.isNotEmpty())scope.launch{
            busy=true
            val loaded=withContext(Dispatchers.IO){uris.mapNotNull{uri->runCatching{
                context.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                library.file(uri)
            }.getOrNull()}}
            songs=(songs+loaded).distinctBy{it.uri};save();busy=false
            message="Added ${loaded.size} audio file(s)"
        }
    }
    val desktopPlaylistImporter=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)scope.launch{
            try {
                val doc=withContext(Dispatchers.IO){context.contentResolver.openInputStream(uri)?.use{Catalog.readLimited(it)}?:error("Cannot open file")}
                val (playlist,missing)=PortableLibrary.desktopPlaylist(org.json.JSONObject(doc),songs)
                playlists=playlists+playlist;save();message="Imported ${playlist.tracks.size} matches · $missing without authorized audio"
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=e.message?:"Invalid desktop playlist"}
        }
    }
    val desktopHistoryImporter=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)scope.launch{
            try{
                val data=withContext(Dispatchers.IO){context.contentResolver.openInputStream(uri)?.use{Catalog.readLimited(it)}?:error("Cannot open history")}
                val (merged,ignored)=PortableLibrary.desktopHistory(data,songs)
                songs=merged;save();message="History totals merged · $ignored unmatched rows"
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=e.message?:"Invalid desktop history"}
        }
    }
    val backupExporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri!=null)scope.launch{
            try{
                val data=PortableLibrary.encode(songs,playlists).toString()
                withContext(Dispatchers.IO){context.contentResolver.openOutputStream(uri,"wt")?.use{it.write(data.toByteArray())}?:error("Cannot open destination")}
                message="Portable backup saved"
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=e.message?:"Backup failed"}
        }
    }
    val backupImporter=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null)scope.launch{
            try{
                val data=withContext(Dispatchers.IO){context.contentResolver.openInputStream(uri)?.use{Catalog.readLimited(it)}?:error("Cannot open backup")}
                val merged=PortableLibrary.merge(LibrarySnapshot(songs,playlists),PortableLibrary.decode(org.json.JSONObject(data)))
                songs=merged.songs;playlists=merged.playlists;save();message="Portable backup merged"
            }catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){message=e.message?:"Invalid backup"}
        }
    }
    val lyricImporter=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){val target=lyricTarget;scope.launch{
            val content=withContext(Dispatchers.IO){runCatching {context.contentResolver.openInputStream(uri)?.bufferedReader()?.use{reader->reader.readText().take(256000)}}.getOrNull()}
            if(content!=null)songs.find{it.id==target}?.let{update(it.copy(lyrics=content))} else message="Could not open lyrics"
        }}
    }
    LaunchedEffect(desktop,lifecycleOwner){
        val client=desktop
        desktopState=null
        desktopRoute=""
        if(client!=null)lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            try{
                while(true){
                    try{desktopState=withContext(Dispatchers.IO){client.state()};desktopError=""}
                    catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(e:Exception){desktopError=e.message?:"Desktop disconnected";desktopState=null}
                    desktopRoute=client.activeRoute
                    delay(if(desktopState==null)5000 else 2000)
                }
            }finally{
                if(followDesktop)runCatching{player?.pause()}
            }
        }
    }
    LaunchedEffect(desktop,autoSync,lifecycleOwner){
        if(desktop!=null&&autoSync)lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(true){syncLibrary(false);delay(60000L)}
        }
    }
    LaunchedEffect(cloud,cloudAuto,lifecycleOwner){
        if(cloud!=null&&cloudAuto)lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(true){syncCloud(false);delay(120000L)}
        }
    }
    LaunchedEffect(desktopState,followDesktop,player,songs){
        if(!followDesktop || player==null)return@LaunchedEffect
        val state=desktopState
        val track=songs.find{it.videoId.isNotBlank()&&it.videoId==state?.optString("id")}
        if(state==null||track==null){player.pause();return@LaunchedEffect}
        val target=state.optLong("position").coerceAtLeast(0)*1000L
        if(player.currentMediaItem?.mediaId!=track.id){
            player.setMediaItem(track.item(),target);player.prepare()
        } else if(kotlin.math.abs(player.currentPosition-target)>2500L)player.seekTo(target)
        player.setPlaybackSpeed(1f)
        if(state.optBoolean("playing"))player.play() else player.pause()
    }
    fun desktopCommand(cmd:String){val client=desktop?:return;scope.launch{
        try{withContext(Dispatchers.IO){client.command(cmd)}}catch(e:Exception){message=e.message?:"Desktop command failed"}
    }}
    val snackbar=remember{SnackbarHostState()}
    LaunchedEffect(message){if(message.isNotBlank()){snackbar.showSnackbar(message);message=""}}
    BackHandler(full||listId!=null){if(full)full=false else listId=null}
    MaterialTheme(typography=typography,colorScheme=darkColorScheme(primary=accent,background=Night,surface=panelColor,onSurface=mainText,onBackground=mainText,secondary=Soft)){
        Scaffold(containerColor=Night,snackbarHost={SnackbarHost(snackbar)},bottomBar={
            if(!full) Column{
                current?.let{s->
                    Surface(color=panelColor,shape=RoundedCornerShape(theme.optDouble("bar",18.0).toFloat().dp),modifier=Modifier.padding(horizontal=12.dp,vertical=6.dp).fillMaxWidth().clickable{full=true}){
                        Column{Row(Modifier.padding(10.dp),verticalAlignment=Alignment.CenterVertically){
                            Art(s,Modifier.size(50.dp),accent)
                            Column(Modifier.padding(start=12.dp).weight(1f)){Text(s.title,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis);Text(s.artist,color=Soft,fontSize=12.sp,maxLines=1)}
                            IconButton(onClick={if(playing)player?.pause() else player?.play()}){Icon(if(playing)Icons.Filled.Pause else Icons.Filled.PlayArrow,"Play or pause")}
                            IconButton(onClick={player?.seekToNextMediaItem()}){Icon(Icons.Filled.SkipNext,"Next")}
                        };LinearProgressIndicator(progress={if(duration>0)(position.toFloat()/duration).coerceIn(0f,1f) else 0f},modifier=Modifier.fillMaxWidth(),color=accent)}
                    }
                }
                NavigationBar(containerColor=Night){
                    navigation.forEachIndexed{i,label->
                        val icon=listOf(
                            Icons.Outlined.Home,
                            Icons.Outlined.Search,
                            Icons.Outlined.LibraryMusic,
                            Icons.Outlined.Group,
                            Icons.Outlined.Settings
                        )[i]
                        NavigationBarItem(selected=tab==i,onClick={tab=i;listId=null},icon={
                            val glyph=appearance.icon(i)
                            if (glyph==null) Icon(icon,null)
                            else Text(glyph,fontFamily=icons,fontSize=22.sp,modifier=Modifier.clearAndSetSemantics {})
                        },label={Text(label,maxLines=1,overflow=TextOverflow.Ellipsis)})
                    }
                }
            }
        }){padding->
            if(full && current!=null){
                val s=current
                val lines=remember(s.lyrics){Lyrics.parse(s.lyrics)}
                Column(Modifier.fillMaxSize().padding(padding).background(Brush.verticalGradient(listOf(accent.copy(alpha=.21f),Night,Night))).statusBarsPadding().padding(20.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={full=false}){Icon(Icons.Filled.KeyboardArrowDown,"Close player")}
                        Text(appearance.label("ui-now-playing","Now playing"),fontSize=11.sp,letterSpacing=2.sp,modifier=Modifier.weight(1f))
                        if(SourcePlayback.song(s.id)==null)IconButton(onClick={update(s.copy(favorite=!s.favorite))}){Icon(if(s.favorite)Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,"Favorite",tint=accent)}
                    }
                    TabRow(selectedTabIndex=panel,containerColor=Color.Transparent){listOf("Cover",appearance.label("settings-lyrics","Lyrics"),appearance.label("ui-up-next","Up next")).forEachIndexed{i,label->Tab(selected=panel==i,onClick={panel=i},text={Text(label)})}}
                    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical=16.dp),contentAlignment=Alignment.Center){
                        when(panel){
                            0 -> Art(s,Modifier.fillMaxWidth().aspectRatio(1f),accent)
                            1 -> if(s.lyrics.isBlank())Column(horizontalAlignment=Alignment.CenterHorizontally){Text("No lyrics imported",color=Soft);Button(onClick={lyricTarget=s.id;lyricImporter.launch(arrayOf("*/*"))}){Text("Import LRC or text")}}else if(lines.isEmpty())LazyColumn{item{Text(s.lyrics,fontSize=22.sp,lineHeight=34.sp)}}else{
                                val active=Lyrics.current(lines,position);val state=rememberLazyListState()
                                LaunchedEffect(active){if(active>=0)state.animateScrollToItem((active-1).coerceAtLeast(0))}
                                LazyColumn(state=state,verticalArrangement=Arrangement.spacedBy(14.dp),contentPadding=PaddingValues(vertical=48.dp)){
                                    itemsIndexed(lines){i,line->
                                        val styled=buildAnnotatedString{
                                            if(i==active && line.words.isNotEmpty()){
                                                line.words.forEach{word->withStyle(SpanStyle(color=if(position>=word.timeMs)accent else Soft.copy(alpha=.52f))){append(word.text)}}
                                            }else append(line.text)
                                        }
                                        Text(styled,fontSize=if(i==active)27.sp else 21.sp,color=if(i==active)accent else Soft.copy(alpha=.65f),fontWeight=if(i==active)FontWeight.Bold else FontWeight.Normal,modifier=Modifier.fillMaxWidth().clickable{player?.seekTo(line.timeMs)})}
                                }
                            }
                            else -> LazyColumn{itemsIndexed(queue){i,id->(songs.find{it.id==id}?:SourcePlayback.song(id))?.let{track->Row(verticalAlignment=Alignment.CenterVertically){SongRow(track,accent,Modifier.weight(1f),{player?.seekTo(i,0)},{editSong=track;dialog="song"});IconButton(onClick={if(i>0)player?.moveMediaItem(i,i-1)},enabled=i>0){Icon(Icons.Filled.KeyboardArrowUp,"Move up")};IconButton(onClick={player?.removeMediaItem(i)}){Icon(Icons.Filled.Close,"Remove from queue")}}}}}
                        }
                    }
                    Text(s.title,fontSize=27.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis);Text(s.artist,fontSize=16.sp,color=Soft)
                    Slider(value=if(duration>0)(position.toFloat()/duration).coerceIn(0f,1f) else 0f,onValueChange={if(duration>0)player?.seekTo((it*duration).toLong())},enabled=duration>0)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(time(position),color=Soft);Text(time(duration),color=Soft)}
                    Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
                        IconButton(onClick={player?.shuffleModeEnabled=!shuffle}){Icon(Icons.Filled.Shuffle,"Shuffle",tint=if(shuffle)accent else Soft)}
                        IconButton(onClick={player?.seekToPrevious()}){Icon(Icons.Filled.SkipPrevious,"Previous",Modifier.size(35.dp))}
                        FilledIconButton(onClick={if(playing)player?.pause()else player?.play()},modifier=Modifier.size(76.dp)){Icon(if(playing)Icons.Filled.Pause else Icons.Filled.PlayArrow,"Play or pause",Modifier.size(36.dp))}
                        IconButton(onClick={player?.seekToNextMediaItem()}){Icon(Icons.Filled.SkipNext,"Next",Modifier.size(35.dp))}
                        IconButton(onClick={player?.repeatMode=(repeat+1)%3}){Icon(if(repeat==Player.REPEAT_MODE_ONE)Icons.Filled.RepeatOne else Icons.Filled.Repeat,"Repeat",tint=if(repeat==Player.REPEAT_MODE_OFF)Soft else accent)}
                    }
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                        TextButton(onClick={dialog="sleep"}){Text(if(sleepMinutes==0)"Sleep" else "Sleep · ${sleepMinutes}m")}
                        TextButton(onClick={dialog="eq"}){Text("EQ · $eqName")}
                        TextButton(onClick={
                            when{
                                loopA<0->loopA=position
                                loopB<0->{
                                    if(position-loopA<500){message="Choose B at least half a second after A"}
                                    else{val chosen=position;effect(LOOP_COMMAND,Bundle().apply{putLong("start",loopA);putLong("end",chosen)}){loopB=chosen}}
                                }
                                else->effect(LOOP_COMMAND,Bundle().apply{putLong("start",-1);putLong("end",-1)}){loopA=-1;loopB=-1}
                            }
                        }){Text(if(loopA<0)"Set A" else if(loopB<0)"Set B" else "Clear A–B")}
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){Text("Speed ${"%.2f".format(speed)}×",color=Soft);Slider(value=speed.coerceIn(.5f,2f),onValueChange={player?.setPlaybackSpeed(it)},valueRange=.5f..2f,modifier=Modifier.weight(1f).padding(start=12.dp))}
                }
            }else{
                LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal=18.dp),verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(top=24.dp,bottom=18.dp)){
                    item{
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Column(Modifier.weight(1f)){Text(when(tab){0->"Aeri";1->"Explore";2->listId?.let{id->playlists.find{it.id==id}?.name}?:"Your library";3->"Jam";else->"Settings"},fontSize=32.sp,fontWeight=FontWeight.Bold)}
                            IconButton(onClick={importer.launch(arrayOf("audio/*"))}){Icon(Icons.Filled.Add,"Import audio")}
                        }
                        if(connectionError)Text("Playback service could not connect",color=MaterialTheme.colorScheme.error)
                        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    when(tab){
                        0->{
                            item{AeriBrandHeader(accent){tab=1}}
                            item{AeriCategoryStrip(accent,listOf("For you","Mixes","Recently played","Favorites","Albums"),homeCategory){homeCategory=it}}
                            item{Surface(color=panelColor,shape=RoundedCornerShape(cardRadius)){Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(accent.copy(alpha=.20f),panelColor))).padding(20.dp)){Text("Mixes of songs",fontSize=20.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.height(4.dp));Text(if(songs.isEmpty())"Import authorized tracks or connect a catalog to build mixes." else "Mixes are derived from your library and listening activity.",color=Soft,fontSize=13.sp);Spacer(Modifier.height(12.dp));Row{Button(onClick={importer.launch(arrayOf("audio/*"))}){Icon(Icons.Filled.Add,null);Spacer(Modifier.width(6.dp));Text("Import music")};Spacer(Modifier.width(8.dp));TextButton(onClick={text="";url="";dialog="url"}){Text("Add audio URL")}}}}}
                            val recents=songs.filter{it.recent>0}.sortedByDescending{it.recent}
                            item{Section(appearance.label("ui-recently-played","Recently played"))}
                            if(recents.isEmpty())item{Text("Play a song to see it here.",color=Soft)} else items(recents.take(10)){s->SongRow(s,accent,onPlay={play(s,recents)},onMenu={editSong=s;dialog="song"})}
                            item{Section("Recommended from your library")}
                            val favoriteArtists=songs.filter{it.favorite||it.plays>0}.map{it.artist}.toSet()
                            val recs=songs.filter{it.plays==0&&it.artist in favoriteArtists}.take(8)
                            if(recs.isEmpty())item{Text("Like or play songs to discover more from those artists.",color=Soft)}
                            else items(recs){s->SongRow(s,accent,onPlay={play(s,recs)},onMenu={editSong=s;dialog="song"})}
                            item{Section("All songs")}
                            items(songs){s->SongRow(s,accent,onPlay={play(s)},onMenu={editSong=s;dialog="song"})}
                        }
                        1->{
                            item{OutlinedTextField(value=search,onValueChange={search=it},leadingIcon={Icon(Icons.Filled.Search,null)},placeholder={Text("Song, artist or YouTube link")},modifier=Modifier.fillMaxWidth(),singleLine=true)}
                            item{AeriCategoryStrip(accent,listOf("Songs","Albums","Artists","Playlists"),searchCategory){category -> searchCategory=category}}
                            item{
                                OutlinedButton(onClick={
                                    val link=VideoLink.parse(search.trim())
                                    if(link!=null)playMatch(link) else message="Paste a YouTube song link or video ID above"
                                },enabled=search.isNotBlank()&&!busy){Text("Play link in Aeri")}
                                Text("Links play matching audio from your library.",color=Soft,fontSize=12.sp)
                                TextButton(onClick={dialog="youtube"},enabled=!busy){Text("Search YouTube videos")}
                            }
                            online?.let { page->
                                item{Section("YouTube · "+page.query)}
                                items(page.videos){video->
                                    TextButton(onClick={playMatch(VideoLink(video.id))}){
                                        Text("${video.title} · ${video.artist}")
                                    }
                                }
                                if(page.next!=null)item{OutlinedButton(onClick={searchOnline(true)},enabled=!busy){Text("Next page")}}
                            }
                            item{OutlinedButton(onClick={dialog="source"},enabled=player!=null&&!busy&&jam==null){Text("Search an Aeri PC source")}}
                            item{OutlinedButton(onClick={dialog="catalog"},enabled=!busy){Text("Connect online catalog")}}
                            item{
                                OutlinedButton(onClick={searchDesktop()},enabled=!busy&&search.isNotBlank()){
                                    Text("Search Aeri PC catalog")
                                }
                                Text("Results come from your paired desktop. Play here or add to the PC queue.",color=Soft,fontSize=12.sp)
                            }
                            if(desktopResults.isNotEmpty()){
                                item{Section("Aeri PC · $desktopQuery")}
                                items(desktopResults){track->
                                    Surface(color=panelColor,shape=RoundedCornerShape(12.dp)){
                                        Column(Modifier.fillMaxWidth().padding(12.dp)){
                                            Text(track.title,fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
                                            Text(track.artist,color=Soft,fontSize=13.sp)
                                            Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                                TextButton(onClick={playMatch(VideoLink(track.id))}){Text("Play in Aeri")}
                                                TextButton(onClick={queueDesktop(track)},enabled=desktop!=null){Text("Add to PC queue")}
                                            }
                                            TextButton(onClick={queueDesktop(track,true)},enabled=desktop!=null){Text("Play next on PC")}
                                        }
                                    }
                                }
                            }
                            item{Section("From your library")}
                            if(searchCategory=="Playlists"){
                                val matches=playlists.filter{it.name.contains(search,true)}
                                if(matches.isEmpty())item{Text("No matching playlists in your library.",color=Soft)}
                                items(matches){p->
                                    Surface(shape=RoundedCornerShape(14.dp),color=panelColor,modifier=Modifier.fillMaxWidth().clickable{tab=2;libraryTab=0;listId=p.id}){Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Filled.QueueMusic,null,tint=accent);Column(Modifier.padding(start=12.dp)){Text(p.name,fontWeight=FontWeight.Bold);Text("${p.tracks.size} tracks",color=Soft)}}}
                                }
                            }else{
                            val results=songs.filter{ song ->
                                val matches=("${song.title} ${song.artist} ${song.album}").contains(search,true)
                                matches && when(searchCategory){
                                    "Albums" -> song.album.isNotBlank()
                                    "Artists" -> song.artist.isNotBlank()
                                    else -> true
                                }
                            }
                            if(results.isEmpty())item{Text("No matches in your library.",color=Soft)}
                            items(results){s->SongRow(s,accent,onPlay={play(s,results)},onMenu={editSong=s;dialog="song"})}
                            }
                        }
                        2->{
                            item{AeriLibraryTabs(libraryTab){libraryTab=it}}
                            val selected=playlists.find{it.id==listId}
                            if(selected!=null){
                                item{Row{TextButton(onClick={listId=null}){Text("All playlists")};TextButton(onClick={playlists=playlists.filter{it.id!=selected.id};save();listId=null}){Text("Delete playlist")}}}
                                val tracks=selected.tracks.mapNotNull{id->songs.find{it.id==id}}
                                if(tracks.isEmpty())item{Text("Use a song menu to add a track.",color=Soft)}
                                items(tracks){s->Row(verticalAlignment=Alignment.CenterVertically){SongRow(s,accent,Modifier.weight(1f),{play(s,tracks)},{editSong=s;dialog="song"});IconButton(onClick={playlists=playlists.map{if(it.id==selected.id)it.copy(tracks=it.tracks-s.id)else it};save()}){Icon(Icons.Filled.Close,"Remove track")}}}
                            }else{
                                when(libraryTab){
                                    0->{
                                        item{Row(verticalAlignment=Alignment.CenterVertically){Section("Playlists",Modifier.weight(1f));TextButton(onClick={text="";dialog="playlist"}){Text("+ New")}}}
                                        if(playlists.isEmpty())item{Text("No playlists yet. Create one and add songs from their menus.",color=Soft)}
                                        items(playlists){p->Surface(shape=RoundedCornerShape(14.dp),color=panelColor,modifier=Modifier.fillMaxWidth().clickable{listId=p.id}){Row(Modifier.padding(17.dp),verticalAlignment=Alignment.CenterVertically){Icon(Icons.Filled.QueueMusic,null,tint=accent);Column(Modifier.padding(start=12.dp).weight(1f)){Text(p.name,fontWeight=FontWeight.Bold);Text("${p.tracks.size} tracks",color=Soft)};Icon(Icons.Filled.ChevronRight,null)}}}
                                        item{Section("Favorites")}
                                        val fav=songs.filter{it.favorite};if(fav.isEmpty())item{Text("Your liked songs appear here.",color=Soft)}else items(fav){s->SongRow(s,accent,onPlay={play(s,fav)},onMenu={editSong=s;dialog="song"})}
                                    }
                                    1->{
                                        item{Section("Songs · ${songs.size}")};if(songs.isEmpty())item{Text("Import local audio or connect an authorized catalog.",color=Soft)}
                                        items(songs){s->SongRow(s,accent,onPlay={play(s)},onMenu={editSong=s;dialog="song"})}
                                    }
                                    2->{
                                        val albums=songs.map{it.album}.filter{it.isNotBlank()}.distinct()
                                        item{Section("Albums · ${albums.size}")};if(albums.isEmpty())item{Text("No album metadata is available yet.",color=Soft)}
                                        items(albums){album->
                                            val tracks=songs.filter{it.album==album}
                                            Surface(shape=RoundedCornerShape(14.dp),color=panelColor,modifier=Modifier.fillMaxWidth().clickable{tracks.firstOrNull()?.let{play(it,tracks)}}){Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Art(tracks.first(),Modifier.size(54.dp),accent);Column(Modifier.padding(start=12.dp).weight(1f)){Text(album,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis);Text("${tracks.size} tracks",color=Soft)}}}
                                        }
                                    }
                                    else->{
                                        val artists=songs.map{it.artist}.filter{it.isNotBlank()}.distinct()
                                        item{Section("Artists · ${artists.size}")};if(artists.isEmpty())item{Text("No artist metadata is available yet.",color=Soft)}
                                        items(artists){artist->val tracks=songs.filter{it.artist==artist};Surface(shape=RoundedCornerShape(14.dp),color=panelColor,modifier=Modifier.fillMaxWidth().clickable{tracks.firstOrNull()?.let{play(it,tracks)}}){Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Box(Modifier.size(54.dp).background(accent.copy(alpha=.35f),CircleShape),contentAlignment=Alignment.Center){Text(artist.take(1).uppercase(),fontWeight=FontWeight.Bold)};Column(Modifier.padding(start=12.dp).weight(1f)){Text(artist,fontWeight=FontWeight.Bold);Text("${tracks.size} tracks",color=Soft)}}}}
                                    }
                                }
                            }
                        }
                        3->{
                            item{Section("Jam")}
                            if(jam==null){
                                item{Text("Create or join a listening session. No participants or connections are simulated.",color=Soft)}
                                item{Button(onClick={dialog="jam"}){Text("Create or join Jam")}}
                            }else{
                                item{Surface(color=panelColor,shape=RoundedCornerShape(16.dp)){Column(Modifier.fillMaxWidth().padding(16.dp)){Text(jamRoom.status,fontWeight=FontWeight.Bold);Text("Room ${jam?.code ?: ""}",color=Soft);Text(if(jamRoom.members.isEmpty())"No participants reported" else jamRoom.members.joinToString(", "),color=Soft,fontSize=13.sp)}}}
                                if(jamRoom.isHost){
                                    item{Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Guest playback controls");Text("Only controls reported by the Jam relay",color=Soft,fontSize=12.sp)};Switch(checked=jamRoom.control,onCheckedChange={jam?.hostControl(it,jamRoom.allowQueue)})}}
                                    item{Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Guest queue requests");Text("Only authorized library tracks may be added",color=Soft,fontSize=12.sp)};Switch(checked=jamRoom.allowQueue,onCheckedChange={jam?.hostControl(jamRoom.control,it)})}}
                                    item{TextButton(onClick={jam?.close(true);jam=null}){Text("End Jam")}}
                                }else{
                                    item{TextButton(onClick={if(!jamRoom.isHost)player?.pause();jam?.close();jam=null}){Text("Leave Jam")}}
                                }
                            }
                            item{Section("Current track")}
                            if(current==null)item{Text("No track is active.",color=Soft)}else item{SongRow(current,accent,onPlay={full=true},{editSong=current;dialog="song"})}
                        }
                        4->{
                            if (appearance.themes.isNotEmpty()) item {
                                Section(appearance.label("settings-themes","Themes"))
                                TextButton(onClick={dialog="themes"}){Text(theme.getString("name"))}
                            }
                            item{
                                Section("Music sources")
                                Button(onClick={dialog="catalog"},enabled=!busy){Text("Connect online catalog")}
                                Text("Search and play tracks from a configured authorized HTTPS catalog.",color=Soft)
                                Section("Portable library")
                                TextButton(onClick={desktopPlaylistImporter.launch(arrayOf("application/json","text/plain"))}){Text("Import Aeri desktop playlist JSON")}
                                TextButton(onClick={desktopHistoryImporter.launch(arrayOf("*/*"))}){Text("Import Aeri desktop history JSONL")}
                                TextButton(onClick={backupExporter.launch("aeri-library.json")}){Text("Export portable library")}
                                TextButton(onClick={backupImporter.launch(arrayOf("application/json","text/plain"))}){Text("Merge portable backup")}
                            }
                            item{
                                Section("Jam · Listen together")
                                Text("Create or join an upstream-compatible room. Each listener needs an authorized audio match. Foreground listening only.",color=Soft)
                                if(jam==null){
                                    Button(onClick={dialog="jam"}){Text("Create or join Jam")}
                                }else{
                                    Text("Room ${jam?.code} · ${jamRoom.status}",fontWeight=FontWeight.Bold)
                                    Text(jamRoom.members.joinToString(", "),color=Soft,maxLines=2)
                                    if(jamRoom.isHost){
                                        Row(verticalAlignment=Alignment.CenterVertically){Text("Guest playback controls",Modifier.weight(1f));Switch(jamRoom.control,{jam?.hostControl(it,jamRoom.allowQueue)})}
                                        Row(verticalAlignment=Alignment.CenterVertically){Text("Guest queue requests",Modifier.weight(1f));Switch(jamRoom.allowQueue,{jam?.hostControl(jamRoom.control,it)})}
                                        TextButton(onClick={jam?.close(true);jam=null}){Text("End Jam")}
                                    }else if(jamRoom.connected){
                                        val tick=jamRoom.tick
                                        val matched=songs.any{it.videoId.isNotBlank()&&it.videoId==tick?.id}
                                        if(tick!=null&&!matched)Text("Waiting for a matching authorized track",color=Soft)
                                        if(jamRoom.control)Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
                                            IconButton(onClick={jam?.request("seek",position-10000)}){Icon(Icons.Filled.Replay10,"Jam back ten seconds")}
                                            IconButton(onClick={jam?.request("prev")}){Icon(Icons.Filled.SkipPrevious,"Jam previous")}
                                            IconButton(onClick={jam?.request("toggle")}){Icon(if(tick?.playing==true)Icons.Filled.Pause else Icons.Filled.PlayArrow,"Jam play or pause")}
                                            IconButton(onClick={jam?.request("skip")}){Icon(Icons.Filled.SkipNext,"Jam next")}
                                            IconButton(onClick={jam?.request("seek",position+10000)}){Icon(Icons.Filled.Forward10,"Jam forward ten seconds")}
                                        }
                                        jamRoom.tracks.take(5).forEachIndexed{index,t->
                                            TextButton(enabled=jamRoom.control,onClick={jam?.request("jump",index.toLong())}){Text(t.title,maxLines=1)}
                                        }
                                    }
                                    TextButton(onClick={if(!jamRoom.isHost)player?.pause();jam?.close();jam=null}){Text("Leave Jam")}
                                }
                                Section("Cloud library")
                                Text("Private encrypted library across your devices, even when the PC is off. No audio files are uploaded.",color=Soft)
                                if(cloud==null)Button(onClick={dialog="cloud"}){Text("Connect cloud sync")}
                                else{
                                    Button(onClick={scope.launch{syncCloud()}},enabled=!cloudBusy){Text(if(cloudBusy)"Syncing…" else "Sync now")}
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f)){Text("Automatic cloud sync");Text("Every two minutes while open",color=Soft,fontSize=12.sp)}
                                        Switch(enabled=!cloudBusy,checked=cloudAuto,onCheckedChange={cloudAuto=it;cloudCredentials.automatic(it)})
                                    }
                                    if(cloudStatus.isNotBlank())Text(cloudStatus,color=Soft)
                                    TextButton(enabled=!cloudBusy,onClick={cloudAuto=false;cloud?.forget();cloud=null;cloudKey="";cloudStatus="";runCatching{cloudCredentials.clear()}.onFailure{message="Could not forget saved cloud pairing"}}){Text("Disconnect cloud")}
                                    TextButton(onClick={dialog="deleteCloud"},enabled=!cloudBusy){Text("Delete encrypted cloud backup",color=MaterialTheme.colorScheme.error)}
                                }
                            }
                            item{Section("Listening statistics");Text("${songs.sumOf{it.plays}} plays  •  ${songs.size} tracks",color=Soft)}
                            items(songs.filter{it.plays>0}.sortedByDescending{it.plays}.take(10)){s->Row{Text(s.title,Modifier.weight(1f),maxLines=1);Text("${s.plays} plays",color=Soft)}}
                            item{
                                Section("Desktop connection")
                                if(desktop==null){Text("Pair your PC over Wi-Fi or a private VPN when away.",color=Soft);Button(onClick={dialog="pair"}){Text("Pair desktop")}}
                                else{
                                    Text(desktopState?.optString("title")?.ifBlank{"Nothing playing"}?:desktopError.ifBlank{"Connecting…"},fontWeight=FontWeight.Bold)
                                    Text(desktopState?.optString("artist")?:"",color=Soft)
                                    Text(desktopRoute.ifBlank{"No reachable route"},color=accent,fontWeight=FontWeight.Medium)
                                    if(desktopState!=null)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                        IconButton(onClick={desktopCommand("prev")}){Icon(Icons.Filled.SkipPrevious,"Desktop previous")}
                                        IconButton(onClick={desktopCommand("toggle")}){Icon(if(desktopState?.optBoolean("playing")==true)Icons.Filled.Pause else Icons.Filled.PlayArrow,"Desktop play or pause")}
                                        IconButton(onClick={desktopCommand("next")}){Icon(Icons.Filled.SkipNext,"Desktop next")}
                                    }
                                    val upcoming=desktopState?.optJSONArray("up_next")
                                    if(upcoming!=null&&upcoming.length()>0){
                                        Text("Up next on PC",fontWeight=FontWeight.Bold)
                                        for(i in 0 until minOf(upcoming.length(),10)){
                                            val row=upcoming.optJSONObject(i)?:continue
                                            val id=row.optString("id");val index=row.optInt("index",-1)
                                            if(DesktopCatalog.validId(id)&&index>=0){
                                                Row(verticalAlignment=Alignment.CenterVertically){
                                                    Column(Modifier.weight(1f)){Text(row.optString("title"),maxLines=1,overflow=TextOverflow.Ellipsis);Text(row.optString("artist"),color=Soft,fontSize=12.sp)}
                                                    IconButton(onClick={val client=desktop;scope.launch{
                                                        try{if(client!=null)withContext(Dispatchers.IO){client.jumpOnPC(index,id)}}
                                                        catch(e:kotlinx.coroutines.CancellationException){throw e}
                                                        catch(e:Exception){message=e.message?:"PC queue changed"}
                                                    }}){Icon(Icons.Filled.PlayArrow,"Play on PC")}
                                                }
                                            }
                                        }
                                    }
                                    Button(onClick={scope.launch{syncLibrary()}},enabled=!syncBusy){Text(if(syncBusy)"Syncing…" else "Sync portable library")}
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f)){Text("Automatic library sync");Text("Every minute while this app is open",color=Soft,fontSize=12.sp)}
                                        Switch(checked=autoSync,onCheckedChange={autoSync=it})
                                    }
                                    if(syncStatus.isNotBlank())Text(syncStatus,color=Soft)
                                    Text("Merges authorized HTTPS tracks, favorites and playlists with the PC bridge. Does not edit the desktop YouTube account.",color=Soft)
                                    val matching=songs.find{it.videoId.isNotBlank() && it.videoId==desktopState?.optString("id")}
                                    if(matching!=null && player!=null)TextButton(onClick={
                                        val client=desktop
                                        val state=desktopState
                                        scope.launch{
                                            try{
                                                if(client!=null&&state?.optBoolean("playing")==true)withContext(Dispatchers.IO){client.command("toggle")}
                                                followDesktop=false;play(matching,listOf(matching));player.seekTo((state?.optLong("position")?:0L)*1000L)
                                                if(state?.optBoolean("playing")!=true)player.pause()
                                            }catch(e:Exception){message=e.message?:"Handoff failed"}
                                        }
                                    }){Text("Continue this matched track on phone")}
                                    Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Follow PC playback");Text("LAN or private VPN · matched tracks, while app is open",color=Soft,fontSize=12.sp)};Switch(checked=followDesktop,onCheckedChange={if(jam==null)followDesktop=it else message="Leave Jam before following PC"})}
                                    if(matching!=null&&current?.id==matching.id&&player!=null)TextButton(onClick={
                                        val client=desktop
                                        val localPosition=position
                                        val localPlaying=playing
                                        scope.launch{
                                            try{
                                                if(client!=null){
                                                    val fresh=withContext(Dispatchers.IO){client.state()}
                                                    check(fresh.optString("id")==matching.videoId){"Desktop track changed"}
                                                    withContext(Dispatchers.IO){
                                                        client.command("seek",localPosition/1000.0)
                                                        if(fresh.optBoolean("playing")!=localPlaying)client.command("toggle")
                                                    }
                                                    followDesktop=false;player.pause();message="Continued on PC"
                                                }
                                            }catch(e:Exception){message=e.message?:"Handoff failed"}
                                        }
                                    }){Text("Continue this track on PC")}
                                    if(followDesktop&&matching==null)Text("Waiting for a track available in your authorized catalog.",color=Soft)
                                    TextButton(onClick={followDesktop=false;autoSync=false;desktop=null;desktopToken="";desktopState=null;desktopResults=emptyList();syncStatus="";desktopRoute=""}){Text("Disconnect")}
                                }
                            }
                            item{Section("About");Text("Unofficial development port · GPL-3.0",color=Soft);Text("Authorized catalogs and local files. Desktop control and portable-library sync use the paired bridge; account-level synchronization is not included.",color=Soft)}
                        }
                    }
                }
            }
        }
        when(dialog){
            "jam"->AlertDialog(onDismissRequest={dialog=""},title={Text("Listen together")},text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text("Join an existing Aeri Jam or create one. Your chosen display name is shared with other members. Audio is never sent to the relay.")
                OutlinedTextField(jamName,{jamName=it.take(40)},label={Text("Display name")})
                OutlinedTextField(jamCode,{jamCode=it.take(20)},label={Text("Room code")})
                OutlinedTextField(jamAddress,{jamAddress=it},label={Text("WSS relay")})
            }},confirmButton={TextButton(enabled=jamName.isNotBlank()&&JamWire.normalize(jamCode)!=null,onClick={connectJam(false)}){Text("Join")}},
                dismissButton={TextButton(enabled=jamName.isNotBlank(),onClick={connectJam(true)}){Text("Create room")}})

            "cloud"->AlertDialog(onDismissRequest={dialog="";cloudKey="";showCloudKey=false},title={Text("Connect cloud library")},text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text("Create a random key for your own devices. Never share the library key with friends; share Jam codes instead. Save the key securely: the server cannot recover it.")
                OutlinedTextField(cloudAddress,{cloudAddress=it},label={Text("HTTPS sync server")},singleLine=true)
                OutlinedTextField(cloudKey,{cloudKey=it},label={Text("Private sync key")},singleLine=true,visualTransformation=if(showCloudKey)androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation())
                Row{
                    TextButton(onClick={cloudKey=CloudCipher.generateKey();showCloudKey=true}){Text("Generate key")}
                    TextButton(onClick={showCloudKey=!showCloudKey}){Text(if(showCloudKey)"Hide" else "Show")}
                }
                if(cloudKey.isNotBlank())TextButton(onClick={
                    val clipboard=context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Aeri private sync key",cloudKey))
                    message="Key copied; store it privately"
                }){Text("Copy private key")}
            }},confirmButton={TextButton(onClick={
                runCatching{CloudLibrary(cloudAddress,cloudKey,context.filesDir).also{cloudCredentials.save(cloudAddress,cloudKey,false)}}.onSuccess{cloud=it;cloudKey="";showCloudKey=false;cloudStatus="Ready to sync";dialog=""}
                    .onFailure{message=it.message?:"Invalid cloud configuration"}
            }){Text("Connect")}},dismissButton={TextButton(onClick={dialog="";cloudKey="";showCloudKey=false}){Text("Cancel")}})
            "deleteCloud"->AlertDialog(onDismissRequest={dialog=""},title={Text("Delete cloud backup?")},text={Text("This deletes the encrypted copy from the server. Local libraries are kept.")},confirmButton={TextButton(onClick={
                val client=cloud;cloudAuto=false;cloudCredentials.automatic(false);dialog=""
                scope.launch{
                    cloudBusy=true
                    try{if(client!=null)withContext(Dispatchers.IO){client.remove()};cloudStatus="Cloud backup deleted";message=cloudStatus}
                    catch(e:kotlinx.coroutines.CancellationException){throw e}
                    catch(e:Exception){message=e.message?:"Cloud delete failed"}
                    finally{cloudBusy=false}
                }
            }){Text("Delete")}},dismissButton={TextButton(onClick={dialog=""}){Text("Cancel")}})

            "sleep"->AlertDialog(onDismissRequest={dialog=""},title={Text("Sleep timer")},text={Column{
                listOf(0,15,30,60,120).forEach{minutes->TextButton(onClick={effect(SLEEP_COMMAND,Bundle().apply{putInt("minutes",minutes)}){sleepMinutes=minutes};dialog=""}){Text(if(minutes==0)"Disable" else "$minutes minutes")}}
            }},confirmButton={TextButton(onClick={dialog=""}){Text("Close")}})
            "themes" -> AlertDialog(onDismissRequest={dialog=""},
                title={Text(appearance.label("settings-themes","Themes"))},
                text={
                    AeriThemeGrid(
                        themes=appearance.themes,
                        accent=accent,
                        selectedId=themeId
                    ) { row ->
                        themeId=row.getString("id")
                        prefs.edit().putString("themeId",themeId).apply()
                        dialog=""
                    }
                },
                confirmButton={TextButton(onClick={dialog=""}){Text(appearance.label("ui-close","Close"))}})
            "eq" -> {
                var bands by remember { mutableStateOf(EqSettings.read(context).second) }
                fun select(name: String, gains: FloatArray? = null) {
                    effect(EQ_COMMAND, Bundle().apply {
                        putString("preset", name)
                        if (gains != null) putFloatArray("gains", gains)
                    }) { eqName = name }
                    dialog = ""
                }
                AlertDialog(onDismissRequest={dialog=""}, title={Text(appearance.label("settings-equalizer","Equalizer"))}, text={
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        val presets = if (NativeCore.loaded) EqSettings.presets else EqSettings.presets.take(4)
                        (listOf("off") + presets).chunked(2).forEach { row ->
                            Row { row.forEach { name ->
                                TextButton(onClick={select(name)}, modifier=Modifier.weight(1f)) {
                                    val key = when(name){
                                        "off" -> "ui-off"
                                        "bass", "treble" -> "settings-eq-$name-boost"
                                        else -> "settings-eq-"+name.replace(' ','-')
                                    }
                                    Text(appearance.label(key,name.replaceFirstChar { it.uppercase() }))
                                }
                            } }
                        }
                        if (NativeCore.loaded) {
                            listOf("31.25","62.5","125","250","500","1k","2k","4k","8k","16k").forEachIndexed { i,hz ->
                                Text("$hz Hz · ${bands[i]} dB")
                                Slider(value=bands[i], onValueChange={ db ->
                                    bands=bands.copyOf().apply { this[i]=db }
                                }, valueRange=-12f..12f, steps=47)
                            }
                        }
                    }
                }, confirmButton={
                    if (NativeCore.loaded) TextButton(onClick={select("custom",bands)}) { Text("Apply") }
                }, dismissButton={TextButton(onClick={dialog=""}){Text("Close")}})
            }
            "pair"->AlertDialog(onDismissRequest={desktopToken="";dialog=""},title={Text("Pair desktop bridge")},text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text("Enter one or both private addresses printed on your PC. For online access, connect both devices to the same private VPN. No port forwarding.")
                OutlinedTextField(desktopAddress,{desktopAddress=it},label={Text("LAN HTTPS address (optional)")},singleLine=true)
                OutlinedTextField(desktopVpnAddress,{desktopVpnAddress=it},label={Text("VPN HTTPS address (optional)")},singleLine=true)
                OutlinedTextField(desktopFingerprint,{desktopFingerprint=it},label={Text("Certificate fingerprint")},singleLine=true)
                OutlinedTextField(desktopToken,{desktopToken=it},label={Text("Pairing token")},singleLine=true,visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation())
            }},confirmButton={TextButton(onClick={runCatching{DesktopClient(desktopAddress,desktopFingerprint,desktopToken,desktopVpnAddress)}.onSuccess{desktop=it;desktopError="";desktopToken="";dialog="";syncStatus="";autoSync=false}.onFailure{message=it.message?:"Invalid pairing details";dialog="";desktopToken=""}}){Text("Connect")}},dismissButton={TextButton(onClick={desktopToken="";dialog=""}){Text("Cancel")}})

            "source"->SourceDialog(search,sourceAddress,{sourceAddress=it},{dialog=""}){ticket,append->
                dialog=""
                if(player!=null && jam==null){
                    val add = append && player.mediaItemCount > 0
                    val keep = if (add) List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }.toSet()
                        else emptySet()
                    if (!SourcePlayback.enqueue(ticket, keep)) message="Source queue is full"
                    else if (add) player.addMediaItem(ticket.song.item())
                    else play(ticket.song,listOf(ticket.song))
                }else message="Leave Jam and reconnect to the player to use this source"
            }
            "youtube"->AlertDialog(onDismissRequest={dialog=""},title={Text("YouTube music videos")},text={Column{
                Text("Use your YouTube Data API key for this session. Results play only when matched to authorized audio in your library.")
                OutlinedTextField(youtubeKey,{youtubeKey=it.take(128)},singleLine=true,label={Text("API key")},
                    visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation())
            }},confirmButton={TextButton(enabled=search.trim().length in 1..200&&youtubeKey.trim().matches(Regex("[A-Za-z0-9_-]{10,128}")),onClick={dialog="";searchOnline()}){Text("Search")}},
                dismissButton={TextButton(onClick={youtubeKey="";if(online?.youtube==true)online=null;dialog=""}){Text("Clear key")}})
            "catalog"->AlertDialog(onDismissRequest={dialog=""},title={Text("Connect music catalog")},text={Column{
                Text("Enter a HTTPS JSON catalog from a provider that permits direct audio playback. Tracks are added to your library.")
                OutlinedTextField(catalogUrl,{catalogUrl=it},label={Text("Catalog URL")},singleLine=true)
            }},confirmButton={TextButton(enabled=Catalog.https(catalogUrl.trim())&&!busy,onClick={dialog="";loadCatalog()}){Text("Load catalog")}},dismissButton={TextButton(onClick={dialog=""}){Text("Cancel")}})
            "url"->AlertDialog(onDismissRequest={dialog=""},title={Text("Add audio stream")},text={Column{Text("Use a direct HTTPS audio URL you are authorized to play.");OutlinedTextField(value=text,onValueChange={text=it},label={Text("Title")});OutlinedTextField(value=url,onValueChange={url=it},label={Text("HTTPS URL")})}},confirmButton={TextButton(enabled=text.isNotBlank()&&VideoLink.direct(url.trim()),onClick={songs=songs+Song(UUID.randomUUID().toString(),text.trim(),"Online audio",url.trim());save();dialog=""}){Text("Add")}},dismissButton={TextButton(onClick={dialog=""}){Text("Cancel")}})
            "playlist"->AlertDialog(onDismissRequest={dialog=""},title={Text("New playlist")},text={OutlinedTextField(value=text,onValueChange={text=it},label={Text("Playlist name")})},confirmButton={TextButton(enabled=text.isNotBlank(),onClick={playlists=playlists+Playlist(UUID.randomUUID().toString(),text.trim(),emptyList());save();dialog=""}){Text("Create")}},dismissButton={TextButton(onClick={dialog=""}){Text("Cancel")}})
            "song"->editSong?.let{s->AlertDialog(onDismissRequest={dialog=""},title={Text(s.title)},text={Column{
                if(jamRoom.connected&&!jamRoom.isHost&&jamRoom.allowQueue&&DesktopCatalog.validId(s.videoId)){
                    TextButton(onClick={if(jam?.add(s)==true)message="Jam request sent";dialog=""}){Text("Add to Jam queue")}
                    TextButton(onClick={if(jam?.add(s,true)==true)message="Jam request sent";dialog=""}){Text("Play next in Jam")}
                }
                if(Catalog.https(s.sourceUrl))TextButton(onClick={runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(s.sourceUrl)))}.onFailure{message="Cannot open source"}}){Text("Track source")}
                if(Catalog.https(s.licenseUrl))TextButton(onClick={runCatching{context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(s.licenseUrl)))}.onFailure{message="Cannot open license"}}){Text("Track license")}
                TextButton(onClick={update(s.copy(favorite=!s.favorite));dialog=""}){Text(if(s.favorite)"Remove favorite" else "Add favorite")}
                TextButton(onClick={player?.addMediaItem(s.item());dialog=""},enabled=player!=null){Text("Add to queue")}
                TextButton(onClick={lyricTarget=s.id;dialog="";lyricImporter.launch(arrayOf("*/*"))}){Text("Import lyrics")}
                playlists.forEach{p->TextButton(onClick={playlists=playlists.map{if(it.id==p.id)it.copy(tracks=(it.tracks+s.id).distinct())else it};save();dialog=""}){Text("Add to ${p.name}")}}
                if(s.downloadable && s.offlineUri.isBlank())TextButton(enabled=!busy,onClick={
                    dialog="";scope.launch{
                        busy=true
                        try{
                            val path=withContext(Dispatchers.IO){Catalog.download(context,s)}
                            songs.find{it.id==s.id}?.let{update(it.copy(offlineUri=path))}?:Catalog.delete(context,s.copy(offlineUri=path))
                            message="Saved for offline listening"
                        }catch(e:kotlinx.coroutines.CancellationException){throw e}
                        catch(e:Exception){message=e.message?:"Download failed"}
                        finally{busy=false}
                    }
                }){Text("Download for offline")}
                if(s.offlineUri.isNotBlank())TextButton(onClick={Catalog.delete(context,s);songs.find{it.id==s.id}?.let{update(it.copy(offlineUri=""))};dialog=""}){Text("Remove offline copy")}
                TextButton(onClick={dialog="remove"}){Text("Remove from library",color=MaterialTheme.colorScheme.error)}
            }},confirmButton={TextButton(onClick={dialog=""}){Text("Close")}})}
            "remove"->editSong?.let{s->AlertDialog(onDismissRequest={dialog=""},title={Text("Remove ${s.title}?")},text={Text("The original audio file will not be deleted.")},confirmButton={TextButton(onClick={Catalog.delete(context,s);songs=songs.filter{it.id!=s.id};playlists=playlists.map{it.copy(tracks=it.tracks-s.id)};player?.let{p->for(i in p.mediaItemCount-1 downTo 0)if(p.getMediaItemAt(i).mediaId==s.id)p.removeMediaItem(i)};save();dialog="";full=false}){Text("Remove")}},dismissButton={TextButton(onClick={dialog=""}){Text("Cancel")}})}
        }
    }
}

@Composable private fun Section(text:String,modifier:Modifier=Modifier){Text(text,modifier.padding(top=12.dp,bottom=5.dp),fontSize=20.sp,fontWeight=FontWeight.Bold)}
@Composable private fun SongRow(song:Song,accent:Color,modifier:Modifier=Modifier,onPlay:()->Unit,onMenu:()->Unit){
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick=onPlay).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Art(song,Modifier.size(54.dp),accent)
        Column(Modifier.weight(1f).padding(start=12.dp)){Text(song.title,fontWeight=FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis);Text(song.artist,color=MaterialTheme.colorScheme.secondary,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
        if(song.offlineUri.isNotBlank())Icon(Icons.Filled.CheckCircle,"Available offline",tint=accent,modifier=Modifier.size(17.dp))
        if(song.favorite)Icon(Icons.Filled.Favorite,"Favorite",tint=accent,modifier=Modifier.size(17.dp))
        if(SourcePlayback.song(song.id)==null)IconButton(onClick=onMenu){Icon(Icons.Filled.MoreVert,"Song options")}
    }
}
@Composable private fun Art(song:Song,modifier:Modifier,accent:Color){
    val context=LocalContext.current
    val image by produceState<android.graphics.Bitmap?>(null,song.uri,song.artwork){value=withContext(Dispatchers.IO){if(!song.uri.startsWith("content:"))Artwork.remote(song.artwork) else runCatching{val r=MediaMetadataRetriever();try{r.setDataSource(context,Uri.parse(song.uri));r.embeddedPicture?.let{bytes->val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds);val sample=maxOf(1,maxOf(bounds.outWidth,bounds.outHeight)/512);BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})}}finally{r.release()}}.getOrNull()}}
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(accent.copy(alpha=.55f),MaterialTheme.colorScheme.surface,MaterialTheme.colorScheme.background))),contentAlignment=Alignment.Center){
        if(image!=null)Image(image!!.asImageBitmap(),contentDescription="Album artwork",contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())else Icon(Icons.Filled.MusicNote,null,tint=accent,modifier=Modifier.fillMaxSize(.38f))
    }
}
