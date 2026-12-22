// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.Equalizer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val SLEEP_COMMAND="dev.byan.aeri.SLEEP"
const val LOOP_COMMAND="dev.byan.aeri.LOOP"
const val EQ_COMMAND="dev.byan.aeri.EQ"

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var engine: ExoPlayer? = null
    @Volatile private var nativeActive=false
    private val nativeScope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private var equalizer: Equalizer? = null
    private val handler=Handler(Looper.getMainLooper())
    private var loopStart:Long=-1
    private var loopEnd:Long=-1
    private var loopMediaId:String?=null
    private var eqPreset="off"
    private val dsp = DesktopEq()
    private var statId:String?=null
    private var statHeard=0L
    private var statCounted=false
    private var statPlaying=false
    private var lastQueuePersist=0L
    private var statClock=android.os.SystemClock.elapsedRealtime()
    private val statsTask=object:Runnable{
        override fun run(){
            val p=engine?:return
            if(nativeActive&&NativeCore.engineError()){
                nativeActive=false
                p.prepare()
                p.play()
            }
            collectHeard(p)
            if(p.isPlaying&&android.os.SystemClock.elapsedRealtime()-lastQueuePersist>=10000L)persistQueue(p)
            if(p.isPlaying)handler.postDelayed(this,1000)
        }
    }
    private fun collectHeard(p:ExoPlayer){
        val now=android.os.SystemClock.elapsedRealtime()
        if(statPlaying)statHeard+=(now-statClock).coerceIn(0L,5000L)
        statClock=now
        val id=statId?:return
        val duration=p.duration.takeIf{it>0&&it!=C.TIME_UNSET}
        if(!statCounted&&ListeningRules.counts(statHeard,duration)){
            Library(this).recordPlay(id);statCounted=true
        }
    }
    private fun persistQueue(p:ExoPlayer){
        lastQueuePersist=android.os.SystemClock.elapsedRealtime()
        // Keep the last restorable library queue during session-only playback.
        val ids=org.json.JSONArray()
        for (i in 0 until p.mediaItemCount) {
            val item = p.getMediaItemAt(i)
            if (item.localConfiguration?.uri?.scheme == "aerisource") return
            ids.put(item.mediaId)
        }
        getSharedPreferences("playback",MODE_PRIVATE).edit()
            .putString("queue",ids.toString()).putInt("index",p.currentMediaItemIndex)
            .putLong("position",p.currentPosition.coerceAtLeast(0)).putBoolean("shuffle",p.shuffleModeEnabled)
            .putInt("repeat",p.repeatMode).apply()
    }
    private fun restoreQueue(p:ExoPlayer){
        runCatching{
            val prefs=getSharedPreferences("playback",MODE_PRIVATE)
            val ids=org.json.JSONArray(prefs.getString("queue","[]"))
            val available=Library(this).songs().associateBy{it.id}
            val oldIndex=prefs.getInt("index",0)
            val oldId=ids.optString(oldIndex)
            val tracks=List(ids.length()){available[ids.getString(it)]}.filterNotNull()
            if(tracks.isNotEmpty()){
                val index=tracks.indexOfFirst{it.id==oldId}.coerceAtLeast(0)
                val pos=if(tracks[index].id==oldId)prefs.getLong("position",0L)else 0L
                p.setMediaItems(tracks.map{it.item()},index,pos.coerceAtLeast(0L))
                p.shuffleModeEnabled=prefs.getBoolean("shuffle",false)
                p.repeatMode=prefs.getInt("repeat",0).coerceIn(0,2)
                p.prepare()
            }
        }
    }
    private val sleepTask=Runnable{engine?.pause()}
    private val loopTask=object:Runnable{
        override fun run(){
            val p=engine?:return
            if(loopStart>=0 && loopEnd>loopStart && p.currentMediaItem?.mediaId==loopMediaId &&
               p.isPlaying && p.currentPosition>=loopEnd) p.seekTo(loopStart)
            if(loopStart>=0 && p.isPlaying)handler.postDelayed(this,100L)
        }
    }
    override fun onCreate() {
        super.onCreate()
        if (NativeCore.loaded) {
            val (name, gains) = EqSettings.read(this)
            eqPreset = name
            dsp.gains = gains
        }
        val player=ExoPlayer.Builder(this, MusicRenderers(this, dsp)).setMediaSourceFactory(AeriMediaSources(this)).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_LOCAL)
            setPreloadConfiguration(ExoPlayer.PreloadConfiguration(5_000_000L))
        }
        engine=player
        restoreQueue(player)
        statId=player.currentMediaItem?.mediaId
        player.addListener(object:Player.Listener{
            override fun onIsPlayingChanged(isPlaying:Boolean){
                collectHeard(player);statPlaying=isPlaying;persistQueue(player)
                handler.removeCallbacks(loopTask)
                if(isPlaying && loopStart>=0)handler.post(loopTask)
                handler.removeCallbacks(statsTask)
                if(isPlaying)handler.postDelayed(statsTask,1000)
            }
            override fun onTimelineChanged(timeline:androidx.media3.common.Timeline,reason:Int){persistQueue(player)}
            override fun onAudioSessionIdChanged(audioSessionId:Int){if (!NativeCore.loaded) applyEq(eqPreset)}
            override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){
                statId=mediaItem?.mediaId;statHeard=0;statCounted=false;statClock=android.os.SystemClock.elapsedRealtime()
                persistQueue(player)
                if(mediaItem?.mediaId!=loopMediaId){loopStart=-1;loopEnd=-1;loopMediaId=null;handler.removeCallbacks(loopTask)}
                nativeActive=false
                val uri=mediaItem?.localConfiguration?.uri?.toString().orEmpty()
                if(VideoLink.direct(uri)){
                    nativeScope.launch {
                        val route=withContext(Dispatchers.IO){
                            NativePlaybackRoute.load(applicationContext,player,uri)
                        }
                        if(route.engine==NativePlaybackRoute.Engine.NATIVE){
                            nativeActive=true
                            player.pause()
                        }else{
                            nativeActive=false
                            player.prepare()
                        }
                    }
                }
            }
        })
        val intent=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val callback=object:MediaSession.Callback{
            override fun onConnect(session:MediaSession,controller:MediaSession.ControllerInfo):MediaSession.ConnectionResult{
                if(controller.packageName!=packageName)return super.onConnect(session,controller)
                val commands=MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(SLEEP_COMMAND,Bundle.EMPTY))
                    .add(SessionCommand(LOOP_COMMAND,Bundle.EMPTY))
                    .add(SessionCommand(EQ_COMMAND,Bundle.EMPTY)).build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
            }
            override fun onPlay(session:MediaSession,controller:MediaSession.ControllerInfo){
                NativePlaybackRoute.play(player,nativeActive)
            }
            override fun onPause(session:MediaSession,controller:MediaSession.ControllerInfo){
                NativePlaybackRoute.pause(player,nativeActive)
            }
            override fun onSeekTo(session:MediaSession,controller:MediaSession.ControllerInfo,positionMs:Long){
                NativePlaybackRoute.seek(player,nativeActive,positionMs)
            }
            override fun onSeekToNextMediaItem(session:MediaSession,controller:MediaSession.ControllerInfo){
                NativePlaybackRoute.stop(player,nativeActive)
                player.seekToNextMediaItem()
            }
            override fun onSeekToPreviousMediaItem(session:MediaSession,controller:MediaSession.ControllerInfo){
                NativePlaybackRoute.stop(player,nativeActive)
                player.seekToPreviousMediaItem()
            }
            override fun onStop(session:MediaSession,controller:MediaSession.ControllerInfo){
                NativePlaybackRoute.stop(player,nativeActive)
            }
            override fun onCustomCommand(session:MediaSession,controller:MediaSession.ControllerInfo,customCommand:SessionCommand,args:Bundle):com.google.common.util.concurrent.ListenableFuture<SessionResult>{
                val success=if(controller.packageName!=packageName)false else when(customCommand.customAction){
                    SLEEP_COMMAND->{
                        val minutes=args.getInt("minutes",-1)
                        if(minutes !in 0..180)false else {
                            handler.removeCallbacks(sleepTask)
                            if(minutes>0)handler.postDelayed(sleepTask,minutes*60000L)
                            true
                        }
                    }
                    LOOP_COMMAND->{
                        val start=args.getLong("start",-1);val end=args.getLong("end",-1)
                        if(start==-1L&&end==-1L){loopStart=-1;loopEnd=-1;loopMediaId=null;handler.removeCallbacks(loopTask);true}
                        else if(start>=0&&end-start>=500&&player.duration!=C.TIME_UNSET&&end<=player.duration&&player.currentMediaItem!=null){
                            loopStart=start;loopEnd=end;loopMediaId=player.currentMediaItem?.mediaId;player.seekTo(start);handler.removeCallbacks(loopTask);handler.post(loopTask);true
                        }else false
                    }
                    EQ_COMMAND->{
                        val preset=args.getString("preset")?:"off"
                        if (NativeCore.loaded) {
                            val gains = EqSettings.curve(preset, args.getFloatArray("gains"))
                            if (gains == null) false else {
                                dsp.gains = gains
                                eqPreset = preset
                                EqSettings.save(this@PlaybackService, preset, gains)
                                true
                            }
                        } else if (preset in listOf("off","flat","bass","treble","vocal") && applyEq(preset)) {
                            eqPreset = preset
                            true
                        } else false
                    }
                    else->false
                }
                return Futures.immediateFuture(SessionResult(if(success)SessionResult.RESULT_SUCCESS else androidx.media3.session.SessionError.ERROR_NOT_SUPPORTED))
            }
        }
        session=MediaSession.Builder(this,player).setSessionActivity(intent).setCallback(callback).build()
        if(player.isPlaying)handler.postDelayed(statsTask,1000)
    }
    private fun applyEq(preset:String):Boolean{
        equalizer?.release();equalizer=null
        if(preset=="off")return true
        val id=engine?.audioSessionId?:return false
        if(id==C.AUDIO_SESSION_ID_UNSET)return false
        return runCatching{
            val eq=Equalizer(0,id)
            equalizer=eq
            val limits=eq.bandLevelRange
            for(i in 0 until eq.numberOfBands.toInt()){
                val hz=eq.getCenterFreq(i.toShort())/1000
                val gain=when(preset){
                    "bass"->if(hz<250)500 else 0
                    "treble"->if(hz>2500)400 else 0
                    "vocal"->if(hz in 300..3000)350 else -100
                    else->0
                }
                eq.setBandLevel(i.toShort(),gain.coerceIn(limits[0].toInt(),limits[1].toInt()).toShort())
            }
            eq.enabled=true
            true
        }.getOrElse{equalizer?.release();equalizer=null;false}
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession?=session
    override fun onDestroy() {
        engine?.let{collectHeard(it);persistQueue(it)}
        nativeScope.cancel()
        NativeCore.engineStop()
        handler.removeCallbacksAndMessages(null)
        equalizer?.release();equalizer=null
        session?.let{it.player.release();it.release()}
        SourcePlayback.clear()
        engine=null;session=null
        super.onDestroy()
    }
}
