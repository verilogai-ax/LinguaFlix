package app.linguaflix.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.ZipInputStream

class StudyNotesTest {
    private fun note(start: Long, text: String, title: String = "Wednesday S01E01") =
        StudyNote(title, start, start + 2000, text, null, 5, 1000)

    @Test fun sameSentenceIsMergedAndMovedToEnd() {
        var list = StudyNotes.add(emptyList(), note(1000, "Hi"))
        list = StudyNotes.add(list, note(5000, "Bye"))
        list = StudyNotes.add(list, note(1000, "Hi").copy(korean = "안녕"))
        assertEquals(listOf("Bye", "Hi"), list.map { it.text })
        assertEquals(10, list.last().repeats)
        assertEquals("안녕", list.last().korean)
    }

    @Test fun encodeDecodeRoundTripWithTabsAndNewlines() {
        val list = listOf(note(1000, "line one\nline\ttwo \\ end").copy(korean = "한국어"), note(3000, "").copy(korean = null))
        assertEquals(list, StudyNotes.decode(StudyNotes.encode(list)))
    }

    @Test fun decodeSkipsBrokenLines() {
        assertEquals(emptyList<StudyNote>(), StudyNotes.decode("garbage\n\n"))
    }

    @Test fun docxHasEscapedDocument() {
        val bytes = DocxWriter.build(listOf(note(723_450, "Tom & \"Jerry\" <run>").copy(korean = "톰과 제리")), 0)
        val files = mutableMapOf<String, String>()
        ZipInputStream(bytes.inputStream()).use { z ->
            while (true) { val e = z.nextEntry ?: break; files[e.name] = z.readBytes().toString(Charsets.UTF_8) }
        }
        assertTrue(files.keys.containsAll(listOf("[Content_Types].xml", "_rels/.rels", "word/document.xml")))
        val doc = files.getValue("word/document.xml")
        assertTrue(doc.contains("Tom &amp; &quot;Jerry&quot; &lt;run&gt;"))
        assertTrue(!doc.contains("<run>"))
        assertTrue(doc.contains("톰과 제리"))
        assertTrue(doc.contains("Wednesday S01E01"))
        assertTrue(doc.contains("12:03.4"))
    }

    @Test fun exportKeepsOnlySentencesRepeatedFiveTimesInTotal() {
        var list = StudyNotes.add(emptyList(), note(1000, "a").copy(repeats = 3))
        list = StudyNotes.add(list, note(5000, "b").copy(repeats = 5))
        list = StudyNotes.add(list, note(9000, "c").copy(repeats = 2))
        list = StudyNotes.add(list, note(1000, "a").copy(repeats = 2))
        assertEquals(listOf("b", "a"), StudyNotes.forExport(list).map { it.text })
    }
}
