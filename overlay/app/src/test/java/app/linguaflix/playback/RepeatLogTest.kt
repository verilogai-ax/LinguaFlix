package app.linguaflix.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatLogTest {
    @Test fun logKeepsLast50() {
        val l = RepeatLog(); repeat(60) { l.add(it * 1000L, "e$it") }
        val lines = l.text().lines(); assertEquals(50, lines.size); assertTrue(lines.first().endsWith("e10"))
    }
}
