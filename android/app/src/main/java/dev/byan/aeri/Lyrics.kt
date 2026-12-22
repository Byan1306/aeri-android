// SPDX-License-Identifier: GPL-3.0-only
package dev.byan.aeri

data class LyricWord(val timeMs: Long, val text: String)
data class LyricLine(val timeMs: Long, val text: String, val words: List<LyricWord> = emptyList())
object Lyrics {
    private val stamp = Regex("""\[(\d{1,5}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val wordStamp = Regex("""<(\d{1,5}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val offset = Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    fun parse(text: String): List<LyricLine> {
        val shift = offset.find(text)?.groupValues?.get(1)?.toLongOrNull()?.coerceIn(-3600000, 3600000) ?: 0
        return text.lineSequence().flatMap { line ->
            val matches = stamp.findAll(line).toList()
            val body = stamp.replace(line, "").trim()
            val words = wordStamp.replace(body, "").trim()
            matches.asSequence().mapNotNull {
                val min = it.groupValues[1].toLong()
                val sec = it.groupValues[2].toLong()
                if (sec >= 60 || words.isEmpty()) null else {
                    val frac = it.groupValues[3].padEnd(3,'0').toLongOrNull() ?: 0
                    val start = (min * 60000 + sec * 1000 + frac + shift).coerceAtLeast(0)
                    val marks = wordStamp.findAll(body).toList()
                    val timed = marks.mapIndexedNotNull { i, mark ->
                        val seconds = mark.groupValues[2].toLong()
                        val value = body.substring(mark.range.last + 1, marks.getOrNull(i+1)?.range?.first ?: body.length)
                        if (seconds >= 60 || value.isBlank()) null else LyricWord(
                            (mark.groupValues[1].toLong() * 60000 + seconds * 1000 +
                             (mark.groupValues[3].padEnd(3,'0').toLongOrNull() ?: 0) + shift).coerceAtLeast(start), value)
                    }
                    LyricLine(start, words, timed)
                }
            }
        }.sortedBy { it.timeMs }.toList()
    }
    fun current(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0; var hi = lines.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) lo = mid + 1 else hi = mid
        }
        return lo - 1
    }
}
