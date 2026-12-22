// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

/** JNI adapter to the extracted GPL original algorithms. Local dev builds may use the tested Kotlin fallback. */
object NativeCore {
    val loaded:Boolean=runCatching{System.loadLibrary("aeri_core");true}.getOrDefault(false)
    @JvmStatic private external fun nativeCounts(heardMs:Long,lengthMs:Long):Boolean
    @JvmStatic private external fun nativeValidCode(packed:Long):Boolean
    fun counts(heardMs:Long,lengthMs:Long?):Boolean? =
        if(loaded)runCatching{nativeCounts(heardMs,lengthMs?:-1L)}.getOrNull()else null
    fun validCode(code:String):Boolean? {
        if(code.length!=6||code.any{it.code>127})return false
        if(!loaded)return null
        var packed=0L
        code.forEachIndexed{i,c->packed=packed or (c.code.toLong() shl (i*8))}
        return runCatching{nativeValidCode(packed)}.getOrNull()
    }
}
