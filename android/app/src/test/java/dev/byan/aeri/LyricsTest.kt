package dev.byan.aeri
import org.junit.Assert.*
import org.junit.Test
class LyricsTest {
    @Test fun multipleTimestampsAndOffset() {
        val lines = Lyrics.parse("[offset:-100]\n[00:03.50][00:05.001]Hello\n[00:01.2]First")
        assertEquals(listOf(1100L,3400L,4901L), lines.map { it.timeMs })
        assertEquals(-1, Lyrics.current(lines,1099))
        assertEquals(0, Lyrics.current(lines,1100))
        assertEquals(2, Lyrics.current(lines,9000))
    }
    @Test fun enhancedWords() {
        val line = Lyrics.parse("[00:01.00]<00:01.00>Hello <00:01.50>world").single()
        assertEquals("Hello world",line.text)
        assertEquals(listOf(1000L,1500L),line.words.map { it.timeMs })
        assertEquals("Hello ",line.words.first().text)
    }
    @Test fun rejectsMalformedSeconds() = assertTrue(Lyrics.parse("[00:99]bad").isEmpty())
}
