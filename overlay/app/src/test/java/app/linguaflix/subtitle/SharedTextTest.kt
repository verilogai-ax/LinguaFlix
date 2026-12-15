package app.linguaflix.subtitle

import app.linguaflix.ui.SubtitleImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SharedTextTest {
    @Test fun sharedSrtTextBecomesAFile() {
        val text = "1\n00:00:01,000 --> 00:00:02,000\nHello\n"
        val picked = SubtitleImport.fromSharedText(text)!!
        assertEquals(text, String(picked.bytes))
        val cues = (SubtitleFile.read(picked.name, picked.bytes, "en") as SubtitleFile.Result.Ok).cues
        assertEquals("Hello", cues.single().text)
    }

    @Test fun ordinaryTextOrNothingIsIgnored() {
        assertNull(SubtitleImport.fromSharedText("https://example.com/sub.srt"))
        assertNull(SubtitleImport.fromSharedText(null))
    }
}
