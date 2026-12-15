package app.linguaflix.study

import app.linguaflix.playback.RepeatController
import app.linguaflix.subtitle.Cue
import app.linguaflix.subtitle.CueTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class StudyExportTest {
    private val a = StudyItem("Dark S01E01", 1000, 2000, "Tom & \"Jerry\" <run>", "톰과 제리", 10)

    @Test fun itemsRoundTripThroughText() {
        val b = StudyItem("Dark", 5000, 9000, null, null, 20)
        val tricky = a.copy(text = "line\twith\ttabs\nand \\ slash")
        assertEquals(listOf(tricky, b), StudyList.parse(StudyList.format(listOf(tricky, b))))
    }

    @Test fun sameSentenceIsKeptOnce() {
        val list = StudyList.add(StudyList.add(emptyList(), a), a.copy(startMs = 1300, savedAt = 99))
        assertEquals(1, list.size)
        assertEquals(2, StudyList.add(list, a.copy(title = "Other")).size)
    }

    @Test fun docxHasEscapedTextAndKorean() {
        val files = unzip(Docx.build("LinguaFlix 반복한 문장", listOf(a, StudyItem("Dark S01E01", 5000, 9000, null, null, 11))))
        assertTrue(files.containsKey("[Content_Types].xml"))
        assertTrue(files.containsKey("_rels/.rels"))
        val doc = files.getValue("word/document.xml")
        assertTrue(doc.contains("Tom &amp; &quot;Jerry&quot; &lt;run&gt;"))
        assertTrue(doc.contains("톰과 제리"))
        assertTrue(doc.contains("Dark S01E01"))
        assertTrue(doc.contains("0:05.0 → 0:09.0"))
        assertFalse(doc.contains("<run>"))
    }

    @Test fun controllerReportsFinishedRepeats() {
        val track = CueTrack(listOf(Cue(1000, 2000, "hi")), 0)
        val done = mutableListOf<Pair<Long, Long>>()
        val r = RepeatController({ track }).apply { onCompleted = { s, e -> done += s to e } }
        r.tapRepeat(1600, 2, 4000)
        var pos = 1600L
        repeat(200) { val prev = pos; pos += 100; r.onTick(pos, prev)?.let { pos = it; r.onTick(pos, prev) } }
        assertEquals(listOf(1000L to 2000L), done)
    }

    @Test fun endlessRepeatCountsAfterFive() {
        val track = CueTrack(listOf(Cue(1000, 2000, "hi")), 0)
        var n = 0
        val r = RepeatController({ track }).apply { onCompleted = { _, _ -> n++ } }
        r.tapRepeat(1600, null, 4000)
        var pos = 1600L
        repeat(400) { val prev = pos; pos += 100; r.onTick(pos, prev)?.let { pos = it; r.onTick(pos, prev) } }
        assertEquals(1, n)
    }

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val out = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) { val e = z.nextEntry ?: break; out[e.name] = z.readBytes().toString(Charsets.UTF_8) }
        }
        return out
    }
}
