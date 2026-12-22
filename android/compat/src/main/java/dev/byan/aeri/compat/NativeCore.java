package dev.byan.aeri.compat;

import android.content.Context;
import java.util.Locale;

/** Java/JNI adapter to the original Aeri Rust modules, not a separate music client. */
public final class NativeCore {
    static { System.loadLibrary("aeri_android"); }
    private NativeCore() {}
    public static void initialize(Context context) {
        initializeNative(context.getApplicationContext().getFilesDir().getAbsolutePath(), Locale.getDefault().toLanguageTag());
    }
    private static native void initializeNative(String directory, String language);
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
}
