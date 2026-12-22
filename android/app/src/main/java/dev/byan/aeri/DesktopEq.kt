// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

/** Indices follow src/audio/eq.rs. Only the Rust implementation owns the curves. */
internal object EqSettings {
    val presets = listOf("flat", "bass", "treble", "vocal", "rock", "pop",
        "electronic", "acoustic", "classical", "late night")

    fun curve(name: String, custom: FloatArray? = null): FloatArray? {
        if (name == "off") return FloatArray(10)
        if (!NativeCore.loaded) return null
        if (name == "custom") return custom?.copyOf()?.takeIf {
            it.size == 10 && it.all { gain -> gain in -12f..12f }
        }
        val index = presets.indexOf(name)
        if (index < 0) return null
        return FloatArray(10).takeIf { NativeCore.nativePreset(index, it) }
    }

    fun read(context: Context): Pair<String, FloatArray> {
        val prefs = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
        val name = prefs.getString("eq", "off") ?: "off"
        val gains = curve(name, FloatArray(10) { prefs.getFloat("eqBand$it", 0f) })
        return if (gains != null) name to gains else "off" to FloatArray(10)
    }

    fun save(context: Context, name: String, gains: FloatArray) {
        val editor = context.getSharedPreferences("playback", Context.MODE_PRIVATE).edit()
        if (name == "custom") gains.forEachIndexed { i, gain -> editor.putFloat("eqBand$i", gain) }
        editor.putString("eq", name).apply()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class DesktopEq : BaseAudioProcessor() {
    @Volatile var gains = FloatArray(10)
    private var generation = 0L
    private var filtering = false

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT &&
            inputAudioFormat.channelCount in 1..8 && inputAudioFormat.sampleRate in 8000..384000)
            inputAudioFormat else AudioFormat.NOT_SET

    override fun onFlush() {
        generation = nextGeneration.incrementAndGet()
        filtering = false
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        output.put(inputBuffer)
        output.flip()
        val snapshot = gains
        // Avoid JNI for unfiltered sessions. After enabling, let Rust glide back to flat.
        if (!filtering && snapshot.any { it != 0f }) filtering = true
        if (filtering && NativeCore.loaded) {
            NativeCore.nativePcm(output, size, generation, inputAudioFormat.sampleRate,
                inputAudioFormat.channelCount, snapshot)
        }
    }

    companion object {
        private val nextGeneration = AtomicLong()
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MusicRenderers(context: Context, private val eq: DesktopEq) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(false)
        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
        .setAudioProcessors(arrayOf(eq))
        .build()
}
