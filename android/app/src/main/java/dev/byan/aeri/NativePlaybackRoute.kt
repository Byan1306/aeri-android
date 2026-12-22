// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer

/** Chooses the native route only after a bounded local file is decodable.
 *  ExoPlayer remains the required fallback and is never hidden behind a feature flag.
 */
internal object NativePlaybackRoute {
    enum class Engine { NATIVE, EXO }

    data class Route(val engine: Engine, val positionMs: Long = 0)

    suspend fun load(context: Context, player: ExoPlayer, url: String): Route {
        if (!NativeCore.loaded) return Route(Engine.EXO)
        return runCatching {
            val file = ProgressiveCache.prepare(context, url)
            if (NativeCore.engineLoadPath(file.absolutePath)) Route(Engine.NATIVE)
            else Route(Engine.EXO)
        }.getOrElse { Route(Engine.EXO) }
    }

    fun play(player: ExoPlayer, nativeActive: Boolean): Long =
        if (nativeActive) NativeCore.engineResume()
        else run { player.play(); 0L }

    fun pause(player: ExoPlayer, nativeActive: Boolean): Long =
        if (nativeActive) NativeCore.enginePause()
        else run { player.pause(); 0L }

    fun seek(player: ExoPlayer, nativeActive: Boolean, positionMs: Long): Boolean =
        if (nativeActive) NativeCore.engineSeek(positionMs)
        else run { player.seekTo(positionMs.coerceAtLeast(0)); true }

    fun position(player: ExoPlayer, nativeActive: Boolean): Long =
        if (nativeActive) NativeCore.enginePosition().takeIf { it >= 0 } ?: player.currentPosition
        else player.currentPosition

    fun stop(player: ExoPlayer, nativeActive: Boolean) {
        if (nativeActive) NativeCore.engineStop()
        player.stop()
    }
}
