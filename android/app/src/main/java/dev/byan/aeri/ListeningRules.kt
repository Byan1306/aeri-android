// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

/** Kotlin adaptation of the upstream src/history.rs counts function.
 * A play counts after half a track of at least 30 s, or four minutes, whichever is less.
 */
object ListeningRules {
    fun counts(heardMs:Long,durationMs:Long?):Boolean {
        NativeCore.counts(heardMs,durationMs)?.let{return it}
        val length=durationMs?.takeIf{it>0}
        return if(length==null)heardMs>=240000L else length>=30000L&&heardMs>=minOf(length/2,240000L)
    }
}
