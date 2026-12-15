package app.linguaflix.subtitle

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleParserTest {
    @Test fun parsesSrtWithTagsAndMultiline() {
        val srt = "1\r\n00:00:01,000 --> 00:00:02,500\r\n<i>I'm</i> sorry.\r\n\r\n2\r\n00:00:03,000 --> 00:00:04,000\r\n{\\an8}Wait!\r\nDon't go.\r\n"
        assertEquals(listOf(Cue(1000, 2500, "I'm sorry."), Cue(3000, 4000, "Wait!\nDon't go.")), SubtitleParser.parse("a.srt", srt))
    }

    @Test fun parsesVttWithShortTimestamps() {
        assertEquals(listOf(Cue(3000, 4000, "A")), SubtitleParser.parse("a.vtt", "WEBVTT\n\n00:03.000 --> 00:04.000 align:start\nA\n"))
    }

    @Test fun detectsVttByHeaderEvenWithSrtName() {
        assertEquals(1, SubtitleParser.parse("a.srt", "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nA\n").size)
    }

    @Test fun sortsAndSkipsEmptyAndBrokenBlocks() {
        val srt = "2\n00:00:05,000 --> 00:00:06,000\nB\n\n1\n00:00:01,000 --> 00:00:02,000\n \n\nx\ngarbage\n\n3\n00:00:03,000 --> 00:00:04,000\nA\n"
        assertEquals(listOf(3000L, 5000L), SubtitleParser.parse("a.srt", srt).map { it.startMs })
    }
}
