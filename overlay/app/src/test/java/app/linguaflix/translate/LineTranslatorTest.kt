package app.linguaflix.translate

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class LineTranslatorTest {
    @Test fun sameLineTranslatedOnce() = runBlocking {
        var calls = 0
        val t = LineTranslator({ calls++; "번역:$it" })
        assertEquals("번역:Hi there", t.translate("Hi\nthere")); t.translate("Hi\nthere")
        assertEquals(1, calls); assertEquals("번역:Hi there", t.cached("Hi\nthere"))
    }
    @Test fun failuresAreNotCached() = runBlocking {
        var fail = true
        val t = LineTranslator({ if (fail) throw IllegalStateException("offline") else "ok" })
        assertThrows(IllegalStateException::class.java) { runBlocking { t.translate("a") } }
        assertNull(t.cached("a")); fail = false; assertEquals("ok", t.translate("a"))
    }
    @Test fun oldestEntriesEvicted() = runBlocking {
        val t = LineTranslator({ it.uppercase() }, capacity = 2)
        t.translate("a"); t.translate("b"); t.translate("c")
        assertNull(t.cached("a")); assertEquals("C", t.cached("c"))
    }
    @Test fun failedLineWaitsBeforeRetry() = runBlocking {
        var now = 0L
        val t = LineTranslator({ throw IllegalStateException("x") }, now = { now }, retryAfterMs = 15000)
        assertTrue(t.canTry("a")); runCatching { t.translate("a") }
        now = 5000; assertFalse(t.canTry("a")); assertTrue(t.canTry("b"))
        now = 16000; assertTrue(t.canTry("a"))
    }
}
