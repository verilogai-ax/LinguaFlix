package app.linguaflix.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CueTrackTest {
    private fun track(offset: Long = 0) =
        CueTrack(listOf(Cue(1000, 2000, "a"), Cue(3000, 4000, "b"), Cue(6000, 7000, "c")), offset)

    @Test fun indexAtAndGap() { val t = track(); assertEquals(0, t.indexAt(1500)); assertEquals(-1, t.indexAt(2500)); assertEquals(0, t.lastStartedIndex(2500)) }
    @Test fun offsetShiftsTimes() { val t = track(offset = 500); assertEquals(-1, t.indexAt(1200)); assertEquals(0, t.indexAt(1600)); assertEquals(1500, t.startMs(0)) }
    @Test fun negativeOffsetClampsToZero() { val t = track(offset = -1500); assertEquals(0L, t.startMs(0)); assertEquals(500L, t.endMs(0)) }
    @Test fun nextStartFromGapAndInside() { val t = track(); assertEquals(3000L, t.nextStart(2500)); assertEquals(6000L, t.nextStart(3500)); assertNull(t.nextStart(6500)) }
    @Test fun previousStartRestartsOrGoesBack() { val t = track(); assertEquals(3000L, t.previousStart(3500 + 1000)); assertEquals(1000L, t.previousStart(3200)); assertEquals(3000L, t.previousStart(5000)) }
    @Test fun emptyTrack() { val t = CueTrack(emptyList()); assertEquals(-1, t.indexAt(0)); assertNull(t.nextStart(0)); assertNull(t.previousStart(0)) }
}
