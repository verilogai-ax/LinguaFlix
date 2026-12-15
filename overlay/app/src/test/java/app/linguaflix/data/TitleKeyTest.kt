package app.linguaflix.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TitleKeyTest {
    @Test fun normalizesTitles() {
        assertEquals("stranger_things_s4_e1", titleKey("Stranger Things: S4 – E1"))
        assertEquals("ハイキュー", titleKey("ハイキュー!!"))
        assertEquals("untitled", titleKey("  !!  "))
        assertEquals(80, titleKey("a".repeat(200)).length)
    }
}
