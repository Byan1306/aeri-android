// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class DesktopEqTest {
    @Test fun originalCurvesAndInvalidFrames() {
        assertTrue(NativeCore.loaded)
        EqSettings.presets.forEach { assertEquals(10, requireNotNull(EqSettings.curve(it)).size) }
        assertNull(EqSettings.curve("custom", FloatArray(10) { Float.NaN }))
        assertNull(EqSettings.curve("custom", FloatArray(9)))
        val buffer = ByteBuffer.allocateDirect(4)
        assertFalse(NativeCore.nativePcm(buffer, 8, 1, 48000, 2, FloatArray(10)))
        assertFalse(NativeCore.nativePcm(buffer, 2, 1, 48000, 2, FloatArray(10)))
        assertFalse(NativeCore.nativePreset(-1, FloatArray(10)))
    }

    @Test fun media3FilterFlushAndChannelIsolation() {
        val processor = DesktopEq()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        fun block(impulse: Int): ByteArray {
            val input = ByteBuffer.allocateDirect(2048).order(ByteOrder.LITTLE_ENDIAN)
            input.putShort(0,impulse.toShort())
            processor.queueInput(input)
            assertFalse(input.hasRemaining())
            val out = processor.output
            return ByteArray(out.remaining()).also { out.get(it) }
        }
        val flat = block(30000)
        processor.gains = requireNotNull(EqSettings.curve("rock"))
        processor.flush()
        val wet = block(30000)
        assertEquals(2048,wet.size)
        assertFalse(flat.contentEquals(wet))
        assertTrue(wet.drop(4).any { it.toInt()!=0 })
        assertTrue(wet.indices.all { it%4 < 2 || wet[it].toInt()==0 })
        processor.flush()
        assertArrayEquals(ByteArray(2048),block(0))
        processor.reset()
    }
}
