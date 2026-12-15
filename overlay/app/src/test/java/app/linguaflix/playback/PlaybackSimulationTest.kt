package app.linguaflix.playback

import app.linguaflix.notes.StudyNote
import app.linguaflix.notes.StudyNotes
import app.linguaflix.subtitle.Cue
import app.linguaflix.subtitle.CueTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whole flows against a fake Netflix: position moves 100ms per tick, a seek lands after [lagTicks] ticks
 * (the media session reports late), and every finished loop goes through StudyNotes like the service does.
 */
class PlaybackSimulationTest {
    private val track = CueTrack(listOf(
        Cue(10_000, 12_000, "Where were you?"),
        Cue(12_500, 13_000, "Out."),
        Cue(20_000, 23_000, "You can't keep doing this."),
    ), 0)

    private inner class Sim(var pos: Long, private val lagTicks: Int, tr: CueTrack? = track, private val landOffsetMs: Long = 0) {
        val log = RepeatLog()
        val ctl = RepeatController({ tr }, log = log)
        var notes = emptyList<StudyNote>()
        val seeksTo = mutableListOf<Long>()
        private var pending: Long? = null
        private var wait = 0
        private var prev = pos
        init { ctl.onFinished = { m -> StudyNotes.fromLoop(m, tr, "Show S01E01", { null }, 0)?.let { notes = StudyNotes.add(notes, it) } } }

        fun seek(to: Long) { seeksTo += to; pending = to; wait = lagTicks }

        fun tick() {
            val p = pending
            if (p != null && wait-- <= 0) { pos = maxOf(0, p + landOffsetMs); pending = null } else pos += 100
            ctl.onTick(pos, prev)?.let(::seek)
            prev = pos
        }

        fun run(ms: Long) = repeat((ms / 100).toInt()) { tick() }
    }

    private fun startsOf(s: Sim) = s.seeksTo.distinct()

    @Test fun tapMidSentenceRepeatsItExactlyFiveTimes() {
        for (lag in listOf(0, 1, 3)) {
            val s = Sim(10_000, lag)
            s.run(1_000)                                     // 11.0, inside line 0 (1s in → not "just ended")
            s.ctl.tapRepeat(s.pos, 5, 4000)?.let(s::seek)
            s.run(30_000)
            assertEquals("lag $lag", listOf(10_000L), startsOf(s))
            assertEquals("lag $lag", 5, s.seeksTo.size)
            assertEquals(RepeatMode.Off, s.ctl.mode)
            assertEquals(5, s.notes.single().repeats)
            assertEquals("Where were you?", s.notes.single().text)
        }
    }

    @Test fun tapRightAfterShortLineRepeatsThatLine() {
        val s = Sim(12_400, 1)
        s.run(800)                                           // 13.2: "Out." ended 0.2s ago
        s.ctl.tapRepeat(s.pos, 5, 4000)?.let(s::seek)
        s.run(20_000)
        assertEquals(listOf(12_500L), startsOf(s))
        assertEquals("Out.", s.notes.single().text)
    }

    @Test fun tapJustIntoNewLineRepeatsThePreviousOne() {
        val s = Sim(12_000, 1)
        s.run(1_000)                                         // 13.0 → line 1 (0.5s in, line 0 ended 0.5s before it)
        // 13.0 is the end of "Out." itself → past its end → "Out." just ended.
        s.ctl.tapRepeat(12_700, 5, 4000)?.let(s::seek)       // 0.2s into "Out." → previous line 0 is meant
        s.run(30_000)
        assertEquals("Where were you?", s.notes.single().text)
    }

    @Test fun holdSpanLoopsFiveTimes() {
        val s = Sim(50_000, 2, tr = null)
        val press = s.pos
        s.run(2_000)
        s.ctl.holdRepeat(press, s.pos, 5)?.let(s::seek)
        s.run(30_000)
        assertEquals(listOf(50_000L), startsOf(s))
        assertEquals(6, s.seeksTo.size)                      // the jump back on release + 5 repeats
        assertEquals(5, s.notes.single().repeats)
    }

    @Test fun userJumpAwayKeepsOnlyRepeatsDone() {
        val s = Sim(10_000, 1)
        s.run(1_000)
        s.ctl.tapRepeat(s.pos, 5, 4000)?.let(s::seek)
        s.run(4_500)                                         // about two repeats
        s.pos = 60_000                                       // user seeks far away in Netflix
        s.run(1_000)
        assertEquals(RepeatMode.Off, s.ctl.mode)
        val n = s.notes.single().repeats
        assertTrue("repeats $n", n in 1..3)
        assertTrue(s.log.text().contains("사용자 이동"))
    }

    @Test fun threeThenTwoMakesFiveEvenAfterSyncChange() {
        val tr = CueTrack(track.let { (0 until it.size).map(it::cue) }, 0)
        val s = Sim(10_000, 1, tr)
        s.run(1_000); s.ctl.tapRepeat(s.pos, 3, 4000)?.let(s::seek); s.run(20_000)
        assertTrue(StudyNotes.forExport(s.notes).isEmpty())
        tr.offsetMs = 400                                    // user nudged sync
        s.pos = 10_400; s.run(1_000); s.ctl.tapRepeat(s.pos, 2, 4000)?.let(s::seek); s.run(20_000)
        val out = StudyNotes.forExport(s.notes)
        assertEquals(1, out.size)
        assertEquals(5, out.single().repeats)
    }

    /** Netflix lands a seek on a nearby earlier point (keyframe), seconds before the target. */
    @Test fun seekLandingEarlyStillRepeatsFiveTimes() {
        for (early in listOf(-500L, -2_500L, -4_000L)) for (lag in listOf(0, 2)) {
            val s = Sim(10_000, lag, landOffsetMs = early)
            s.run(1_000)
            s.ctl.tapRepeat(s.pos, 5, 4000)?.let(s::seek)
            s.run(60_000)
            assertEquals("early $early lag $lag: ${s.log.text()}", 5, s.notes.singleOrNull()?.repeats)
            assertEquals(RepeatMode.Off, s.ctl.mode)
        }
    }

    @Test fun seekLandingEarlyHoldLoopFiveTimes() {
        val s = Sim(50_000, 1, tr = null, landOffsetMs = -3_000)
        val press = s.pos
        s.run(2_000)
        s.ctl.holdRepeat(press, s.pos, 5)?.let(s::seek)
        s.run(60_000)
        assertEquals(s.log.text(), 5, s.notes.singleOrNull()?.repeats)
    }

    @Test fun realUserJumpStillReleasesAfterEarlyLanding() {
        val s = Sim(10_000, 1, landOffsetMs = -3_000)
        s.run(1_000)
        s.ctl.tapRepeat(s.pos, 5, 4000)?.let(s::seek)
        s.run(6_000)
        s.pos = 200_000
        s.run(1_000)
        assertEquals(RepeatMode.Off, s.ctl.mode)
    }
}
