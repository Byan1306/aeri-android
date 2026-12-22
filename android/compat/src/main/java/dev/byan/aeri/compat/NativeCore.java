package dev.byan.aeri.compat;

import android.content.Context;
import java.util.Locale;

/** Java/JNI adapter to the original Aeri Rust modules, not a separate music client. */
public final class NativeCore {
    static { System.loadLibrary("aeri_android"); }
    private NativeCore() {}
    public static void initialize(Context context) {
        initializeNative(context.getApplicationContext(), context.getApplicationContext().getFilesDir().getAbsolutePath(), Locale.getDefault().toLanguageTag());
    }
    private static native void initializeNative(Context application, String directory, String language);
    public static native String themesJson();
    public static native String themeJson(String id);
    public static native long openDecoder(String appReadablePath, long durationMs);
    /** Sample rate, channel count, duration milliseconds (-1 if unknown). */
    public static native long[] decoderInfo(long handle);
    /** Bounded interleaved PCM. Call on a worker thread; an empty array means end of source. */
    public static native float[] readPcm(long handle, int maxSamples);
    public static native void seek(long handle, long millis);
    public static native void setEq(long handle, boolean enabled, float[] gains, boolean noClip);
    public static native void closeDecoder(long handle);
    /** Uses Aeri's original CSV/JSON export. Use an app-owned staging path for SAF export. */
    public static native void exportPlaylist(String path, String title, String id, String description, String originalTrackJson);
    // Invoke these from a worker thread. The host must manage audio focus and lifecycle.
    public static native void playFile(String appReadablePath, long durationMs);
    private static native long playbackCommand(int command, long value);
    public static void pause() { playbackCommand(0, 0); }
    public static void resume() { playbackCommand(1, 0); }
    public static void seekPlayback(long milliseconds) { playbackCommand(2, milliseconds); }
    public static void stop() { playbackCommand(3, 0); }
    /** 0 stopped/ended, 1 playing, 2 paused. Native device errors throw. */
    public static long playbackStatus() { return playbackCommand(4, 0); }
    public static void releaseOutput() { playbackCommand(5, 0); }
    public static native void setPlaybackVolume(float volume);
    public static native void setPlaybackEq(boolean enabled, float[] gains, boolean noClip);
    /** Original Aeri catalogue: songs, videos, albums, artists, playlists, community, podcasts, episodes.
     *  Metadata only: does not authorize or start playback. Call off the main thread. */
    public static native String searchMusic(String query, String category, boolean signedIn);
    /** Continuation token from searchMusic or a prior searchMore response. */
    public static native String searchMore(String continuation, boolean signedIn);
    /** Original Aeri unfiltered top result, spelling, artists, albums, playlists. */
    public static native String searchLead(String query, boolean signedIn);
    public static native void setMusicLocale(String language, String country);
    public static native void setMusicRestricted(boolean enabled);
    /** Album, artist and playlist detail parsed by the desktop source. */
    public static native String musicDetail(String kind, String browseId, boolean signedIn);
    public static native String playlistMore(String continuation, boolean signedIn);
    /** Explicit HTTPS media source; disk staging completes before playback. Worker thread only. */
    public static native void playHttps(String url, long durationMs);
}
