// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

/** JNI adapter to the extracted GPL original algorithms. Local dev builds may use the tested Kotlin fallback. */
object NativeCore {
    val loaded:Boolean=runCatching{System.loadLibrary("aeri_core");true}.getOrDefault(false)
    @JvmStatic external fun nativePreview(app: android.content.Context, recording: ByteArray): Int
    @JvmStatic external fun nativePreset(index: Int, output: FloatArray): Boolean
    @JvmStatic external fun nativePcm(buffer: java.nio.ByteBuffer, size: Int, generation: Long,
        rate: Int, channels: Int, gains: FloatArray): Boolean
    @JvmStatic private external fun nativePage(kind: Int, input: ByteArray): ByteArray?
    internal enum class Format(val code: Int) { AERI(0), COMMONS(1), YOUTUBE(2), LINK(3), SOURCE(4), THEMES(5) }
    internal fun page(format: Format, input: ByteArray): org.json.JSONObject {
        check(loaded) { "Native music engine unavailable" }
        require(input.size in 1..2097152)
        val result = nativePage(format.code, input) ?: error("Invalid music response")
        return org.json.JSONObject(result.toString(Charsets.UTF_8))
    }
    @JvmStatic private external fun nativeCounts(heardMs:Long,lengthMs:Long):Boolean
    @JvmStatic private external fun nativeValidCode(packed:Long):Boolean
    @JvmStatic private external fun nativeValidVideoId(lo:Long,hi:Int):Boolean
    @JvmStatic private external fun nativeTickPosition(pos:Long,playing:Boolean,elapsed:Long):Long
    @JvmStatic private external fun nativeEngineLoad(data:ByteArray):Boolean
    @JvmStatic private external fun nativeEngineLoadPath(path:String):Boolean
    @JvmStatic private external fun nativeEngineControl(command:Int):Long
    @JvmStatic private external fun nativeEngineSeek(milliseconds:Long):Boolean
    fun engineLoad(data:ByteArray):Boolean =
        loaded && runCatching{nativeEngineLoad(data)}.getOrDefault(false)
    fun engineLoadPath(path:String):Boolean =
        loaded && path.length<=4096 && runCatching{nativeEngineLoadPath(path)}.getOrDefault(false)
    fun enginePause():Long =
        if(loaded)runCatching{nativeEngineControl(0)}.getOrDefault(-1L)else -1L
    fun engineResume():Long =
        if(loaded)runCatching{nativeEngineControl(1)}.getOrDefault(-1L)else -1L
    fun engineStop():Long =
        if(loaded)runCatching{nativeEngineControl(2)}.getOrDefault(-1L)else -1L
    fun enginePosition():Long =
        if(loaded)runCatching{nativeEngineControl(3)}.getOrDefault(-1L)else -1L
    fun engineError():Boolean =
        loaded && runCatching{nativeEngineControl(4)}.getOrDefault(0L)!=0L
    fun engineSeek(milliseconds:Long):Boolean =
        loaded && runCatching{nativeEngineSeek(milliseconds.coerceIn(0L,86_400_000L))}.getOrDefault(false)
    fun validVideoId(id:String):Boolean? {
        if(id.length!=11||id.any{it.code>127})return false
        if(!loaded)return null
        var lo=0L;var hi=0
        id.forEachIndexed{i,c->if(i<8)lo=lo or (c.code.toLong() shl (i*8)) else hi=hi or (c.code shl ((i-8)*8))}
        return runCatching{nativeValidVideoId(lo,hi)}.getOrNull()
    }
    fun tickPosition(pos:Long,playing:Boolean,elapsed:Long):Long =
        if(loaded)runCatching{nativeTickPosition(pos,playing,elapsed)}.getOrElse{fallbackTick(pos,playing,elapsed)}
        else fallbackTick(pos,playing,elapsed)
    private fun fallbackTick(pos:Long,playing:Boolean,elapsed:Long)=
        (pos.coerceIn(0,86_400_000)+(if(playing)elapsed.coerceIn(0,60_000) else 0)).coerceAtMost(86_400_000)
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
