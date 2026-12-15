package app.linguaflix.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SubtitleFileTest {
    private val srt = "1\n00:00:01,000 --> 00:00:02,000\nHello\n\n2\n00:00:03,000 --> 00:00:04,000\nBye\n"

    private fun ok(r: SubtitleFile.Result): List<Cue> {
        assertTrue("expected cues, got $r", r is SubtitleFile.Result.Ok)
        return (r as SubtitleFile.Result.Ok).cues
    }
    private fun problem(r: SubtitleFile.Result): String {
        assertTrue("expected a problem, got $r", r is SubtitleFile.Result.Problem)
        return (r as SubtitleFile.Result.Problem).message
    }

    @Test fun plainSrt() { assertEquals(2, ok(SubtitleFile.read("a.srt", srt.toByteArray(), "en")).size) }

    @Test fun timestampsWithoutMillisOrWithColonMillis() {
        val t = "1\n00:00:01 --> 00:00:02\nA\n\n2\n00:00:03:500 --> 00:00:04:250\nB\n\n3\n0:00:05.5 -> 0:00:06.75\nC\n"
        assertEquals(listOf(Cue(1000, 2000, "A"), Cue(3500, 4250, "B"), Cue(5500, 6750, "C")), ok(SubtitleFile.read("a.srt", t.toByteArray(), "en")))
    }

    @Test fun cuesWithoutBlankLinesBetween() {
        val t = "1\n00:00:01,000 --> 00:00:02,000\nA\n2\n00:00:03,000 --> 00:00:04,000\nB\nmore\n3\n00:00:05,000 --> 00:00:06,000\nC"
        assertEquals(listOf(Cue(1000, 2000, "A"), Cue(3000, 4000, "B\nmore"), Cue(5000, 6000, "C")), ok(SubtitleFile.read("a.srt", t.toByteArray(), "en")))
    }

    @Test fun utf16WithoutBom() {
        assertEquals(2, ok(SubtitleFile.read("a.srt", srt.toByteArray(Charsets.UTF_16LE), "en")).size)
        assertEquals(2, ok(SubtitleFile.read("a.srt", srt.toByteArray(Charsets.UTF_16BE), "en")).size)
    }

    @Test fun zipWithSrtInside() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("__MACOSX/._x.srt")); z.write(byteArrayOf(0, 1, 2)); z.closeEntry()
            z.putNextEntry(ZipEntry("readme.txt")); z.write("hi".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("Show.S01E01.srt")); z.write(srt.toByteArray()); z.closeEntry()
        }
        assertEquals(2, ok(SubtitleFile.read("Show.zip", out.toByteArray(), "en")).size)
    }

    @Test fun zipWithoutSubtitle() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("readme.txt")); z.write("hi".toByteArray()); z.closeEntry() }
        assertTrue(problem(SubtitleFile.read("a.srt", out.toByteArray(), "en")).contains("압축"))
    }

    @Test fun gzip() {
        val out = ByteArrayOutputStream(); GZIPOutputStream(out).use { it.write(srt.toByteArray()) }
        assertEquals(2, ok(SubtitleFile.read("a.srt.gz", out.toByteArray(), "en")).size)
    }

    @Test fun htmlPageSavedAsSrt() {
        assertTrue(problem(SubtitleFile.read("a.srt", "<!DOCTYPE html><html><body>Download</body></html>".toByteArray(), "en")).contains("웹페이지"))
    }

    @Test fun samiPicksLearningLanguageClass() {
        val smi = """<SAMI><HEAD><STYLE><!-- .KRCC {Name:Korean; lang:ko-KR;} .ENCC {Name:English; lang:en-US;} --></STYLE></HEAD><BODY>
<SYNC Start=1000><P Class=KRCC>안녕
<SYNC Start=1000><P Class=ENCC>Hello<br>there
<SYNC Start=2500><P Class=KRCC>&nbsp;
<SYNC Start=2500><P Class=ENCC>&nbsp;
<SYNC Start=3000><P Class=ENCC>Bye
<SYNC Start=4000><P Class=ENCC>&nbsp;
</BODY></SAMI>"""
        assertEquals(listOf(Cue(1000, 2500, "Hello\nthere"), Cue(3000, 4000, "Bye")), ok(SubtitleFile.read("a.smi", smi.toByteArray(), "en")))
    }

    @Test fun assIsExplained() {
        assertTrue(problem(SubtitleFile.read("a.ass", "[Script Info]\nTitle: x\n".toByteArray(), "en")).contains("ASS"))
    }

    @Test fun noTimingShowsTheStartOfTheFile() {
        val m = problem(SubtitleFile.read("a.srt", "just some text\nnothing else".toByteArray(), "en"))
        assertTrue(m, m.contains("just some text"))
    }
}
