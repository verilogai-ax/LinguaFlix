package app.linguaflix.playback

import app.linguaflix.subtitle.Cue
import app.linguaflix.subtitle.CueTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatControllerTest {
    private fun track() = CueTrack(listOf(Cue(1000, 2000, "a"), Cue(3000, 4000, "b"), Cue(6000, 7000, "c")))
    private fun ctl(): RepeatController { val t = track(); return RepeatController({ t }) }

    @Test fun sentenceRepeatsThenReleases() {
        val r = ctl(); r.toggleSentence(3200, total = 2)             // play + 2 repeats
        assertEquals(3000L, r.onTick(3860, 3600))
        assertNull(r.onTick(3100, 3860))
        assertEquals(3000L, r.onTick(3860, 3700))
        assertNull(r.onTick(3100, 3860))
        assertNull(r.onTick(3900, 3700)); assertEquals(RepeatMode.Off, r.mode)
    }
    @Test fun infiniteSentenceKeepsRepeating() { val r = ctl(); r.toggleSentence(1500, null); repeat(5) { assertEquals(1000L, r.onTick(1900, 1700)); r.onTick(1050, 1900) } }
    @Test fun sentenceFromGapUsesPreviousSentence() { val r = ctl(); r.toggleSentence(5000, 3); assertEquals(RepeatMode.Sentence(1, 3, 0), r.mode) }
    @Test fun userJumpClearsRepeat() { val r = ctl(); r.toggleSentence(3200, null); assertNull(r.onTick(9000, 3300)); assertEquals(RepeatMode.Off, r.mode) }
    @Test fun ourOwnLongAbJumpIsNotUserJump() {
        val r = ctl(); r.tapAb(1500, true); r.tapAb(6500, true)
        assertEquals(1000L, r.onTick(6860, 6700))
        assertNull(r.onTick(6900, 6860))
        assertNull(r.onTick(1100, 6900)); assertEquals(RepeatMode.Ab(1000, 7000), r.mode)
    }
    @Test fun sentenceRepeatFollowsOffsetChange() { val t = track(); val r = RepeatController({ t }); r.toggleSentence(3200, null); t.offsetMs = 500; assertNull(r.onTick(3900, 3800)); assertEquals(3500L, r.onTick(4360, 4200)) }
    @Test fun abSnapsToSentenceBounds() { val r = ctl(); r.tapAb(1500, true); r.tapAb(3500, true); assertEquals(RepeatMode.Ab(1000, 4000), r.mode); assertEquals(1000L, r.onTick(3860, 3700)) }
    @Test fun abFreeModeAndReversedTaps() { val r = ctl(); r.tapAb(5000, false); r.tapAb(2000, false); assertEquals(RepeatMode.Ab(2000, 5000), r.mode) }
    @Test fun abThirdTapClears() { val r = ctl(); r.tapAb(1500, true); r.tapAb(3500, true); r.tapAb(3600, true); assertEquals(RepeatMode.Off, r.mode) }
    @Test fun abWorksWithoutSubtitles() { val r = RepeatController({ null }); r.tapAb(1000, true); r.tapAb(4000, true); assertEquals(RepeatMode.Ab(1000, 4000), r.mode) }
    @Test fun sentenceIgnoredWithoutSubtitles() { val r = RepeatController({ null }); r.toggleSentence(1000, 3); assertEquals(RepeatMode.Off, r.mode) }
    @Test fun abSecondTapTooCloseIsIgnored() { val r = ctl(); r.tapAb(5000, false); r.tapAb(5200, false); assertEquals(RepeatMode.AbPending(5000), r.mode) }
    @Test fun failedSeekRetriesAfterGrace() {
        val r = ctl(); r.toggleSentence(3200, null)
        assertEquals(3000L, r.onTick(3860, 3600))
        repeat(25) { r.onTick(3900, 3880) }                       // Netflix never moved
        assertEquals(3000L, r.onTick(3920, 3900))
    }
    @Test fun staleReportsDoNotConsumeRepeats() {
        val r = ctl(); r.toggleSentence(1500, 3)
        assertEquals(1000L, r.onTick(1900, 1700))
        assertNull(r.onTick(1910, 1900)); assertNull(r.onTick(1920, 1910))
        assertEquals(RepeatMode.Sentence(0, 3, 1), r.mode)
    }
    @Test fun expectedSeekIsNotUserJump() {
        val r = ctl(); r.tapAb(1000, false); r.tapAb(7000, false)
        r.expectSeek(6000, 1500)
        assertNull(r.onTick(1600, 1500))
        assertNull(r.onTick(6000, 1600)); assertEquals(RepeatMode.Ab(1000, 7000), r.mode)
    }
    @Test fun oneRepeatReplaysOnce() {
        val r = ctl(); r.toggleSentence(3200, 1)
        assertEquals(3000L, r.onTick(3860, 3700)); r.onTick(3100, 3860)
        assertNull(r.onTick(3900, 3800)); assertEquals(RepeatMode.Off, r.mode)
    }
    @Test fun slowSeekIsNotRetriedTooSoon() {
        val r = ctl(); r.toggleSentence(3200, null)
        assertEquals(3000L, r.onTick(3860, 3600))
        repeat(15) { assertNull(r.onTick(3900, 3880)) }
    }
    @Test fun farAwayPositionClearsSentenceInsteadOfPullingBack() {
        val r = ctl(); r.toggleSentence(3200, null)
        var p = 3200L
        while (p < 9000) { assertNull(r.onTick(p + 1500, p)); p += 1500; if (r.mode == RepeatMode.Off) break }
        assertEquals(RepeatMode.Off, r.mode)
    }
    @Test fun tinyCueStillPlaysBeforeRepeating() {
        val t = CueTrack(listOf(Cue(1000, 1100, "a"))); val r = RepeatController({ t })
        r.toggleSentence(1000, null)
        assertNull(r.onTick(1000, 950))
        assertEquals(1000L, r.onTick(1350, 1250))
    }
    @Test fun tapRepeatUsesSentenceWithSubtitles() { val r = ctl(); r.tapRepeat(7600, 3, 4000); assertEquals(RepeatMode.Sentence(2, 3, 0), r.mode) }
    @Test fun tapRepeatReplaysWithoutSubtitles() {
        val r = RepeatController({ null }); r.tapRepeat(10000, 2, 4000); assertEquals(RepeatMode.Replay(6000, 10000, 2, 0), r.mode)
        assertEquals(6000L, r.onTick(9860, 9760)); r.onTick(6100, 9860)
        assertEquals(6000L, r.onTick(9860, 9760)); r.onTick(6100, 9860)
        assertNull(r.onTick(9860, 9760)); assertEquals(RepeatMode.Off, r.mode)
    }
    @Test fun replayClampsAtZero() { val r = RepeatController({ null }); r.tapRepeat(2500, 3, 4000); assertEquals(RepeatMode.Replay(0, 2500, 3, 0), r.mode) }
    @Test fun tapRepeatBeforeFirstSentenceReplays() { val r = ctl(); r.tapRepeat(800, 3, 4000); assertEquals(RepeatMode.Replay(0, 800, 3, 0), r.mode) }
    @Test fun tapRepeatAgainClears() { val r = ctl(); r.tapRepeat(3200, 3, 4000); r.tapRepeat(3300, 3, 4000); assertEquals(RepeatMode.Off, r.mode) }
    @Test fun replayTooEarlyIgnored() { val r = RepeatController({ null }); r.tapRepeat(200, 3, 4000); assertEquals(RepeatMode.Off, r.mode) }
    @Test fun replayClearedByUserJump() { val r = RepeatController({ null }); r.tapRepeat(10000, null, 4000); assertNull(r.onTick(30000, 10100)); assertEquals(RepeatMode.Off, r.mode) }
    @Test fun nudgeKeepsLimits() {
        val r = ctl(); r.tapAb(2000, false); r.tapAb(5000, false)
        r.nudge(Edge.A, -500); r.nudge(Edge.B, 500); assertEquals(RepeatMode.Ab(1500, 5500), r.mode)
        r.nudge(Edge.A, 9000); assertEquals(RepeatMode.Ab(5200, 5500), r.mode)
        r.nudge(Edge.A, -99000); assertEquals(RepeatMode.Ab(0, 5500), r.mode)
    }
    @Test fun nudgeReplayAndIgnoreElsewhere() {
        val r = RepeatController({ null }); r.tapRepeat(10000, null, 4000); r.nudge(Edge.B, -500)
        assertEquals(RepeatMode.Replay(6000, 9500, null, 0), r.mode)
        val s = ctl(); s.tapRepeat(4600, 3, 4000); s.nudge(Edge.A, -500); assertEquals(RepeatMode.Sentence(1, 3, 0), s.mode)
    }
    @Test fun tapRepeatLongAfterLastLineReplays() {
        val r = ctl(); r.tapRepeat(10000, 3, 4000); assertEquals(RepeatMode.Replay(6000, 10000, 3, 0), r.mode)
        val s = ctl(); s.tapRepeat(5000, 3, 4000); assertEquals(RepeatMode.Sentence(1, 3, 0), s.mode)
    }
    @Test fun justEndedSentenceRule() {
        val r = ctl(); assertEquals(1000L, r.tapRepeat(3800, 5, 4000)); assertEquals(RepeatMode.Sentence(0, 5, 0), r.mode)
        val s = ctl(); assertNull(s.tapRepeat(4600, 5, 4000)); assertEquals(RepeatMode.Sentence(1, 5, 0), s.mode)
        val f = ctl(); f.tapRepeat(1200, 5, 4000); assertEquals(RepeatMode.Sentence(0, 5, 0), f.mode)
    }
    @Test fun justEndedSeekIsNotUserJump() { val r = ctl(); r.tapRepeat(3800, 5, 4000); assertNull(r.onTick(3900, 3800)); assertNull(r.onTick(1100, 3900)); assertEquals(RepeatMode.Sentence(0, 5, 0), r.mode) }
    @Test fun holdMakesReplayAndSeeksBack() { val r = RepeatController({ null }); assertEquals(10000L, r.holdRepeat(10000, 13500, 5)); assertEquals(RepeatMode.Replay(10000, 13500, 5, 0), r.mode); assertNull(r.onTick(10100, 13500)) }
    @Test fun holdTooShortOrBackwardsIgnored() { val r = RepeatController({ null }); assertNull(r.holdRepeat(10000, 10200, 5)); assertNull(r.holdRepeat(10000, 9000, 5)); assertEquals(RepeatMode.Off, r.mode) }
    @Test fun clearReasonIsLogged() { val l = RepeatLog(); val r = RepeatController({ null }, log = l); r.tapRepeat(10000, null, 4000); r.onTick(30000, 10100); assertTrue(l.text().contains("사용자 이동")) }

    @Test fun onFinishedFiresOnceWhenCountIsDone() {
        val done = mutableListOf<RepeatMode>()
        val r = RepeatController({ null })
        r.onFinished = { done += it }
        r.holdRepeat(10000, 12000, 1)
        assertNull(r.onTick(10100, 12000))
        assertEquals(10000L, r.onTick(11900, 11800))
        r.onTick(10000, 11900)
        assertNull(r.onTick(11900, 11800))
        assertEquals(listOf<RepeatMode>(RepeatMode.Replay(10000, 12000, 1, 1)), done)
        assertEquals(RepeatMode.Off, r.mode)
    }

    @Test fun anyLoopWithARepeatIsReportedWhenItEnds() {
        val track = CueTrack(listOf(Cue(1000, 2000, "hi")), 0)
        val done = mutableListOf<RepeatMode>()
        val r = RepeatController({ track }).apply { onFinished = { done += it } }
        r.tapRepeat(1600, null, 4000)
        var pos = 1600L
        repeat(400) { val prev = pos; pos += 100; r.onTick(pos, prev)?.let { pos = it; r.onTick(pos, prev) } }
        assertEquals(0, done.size)
        r.release(pos, "버튼")
        assertEquals(1, done.size)
        assertTrue((done[0] as RepeatMode.Sentence).played >= 5)
        val q = RepeatController({ track }).apply { onFinished = { done += it } }
        q.tapRepeat(1600, 5, 4000); q.release(1700, "버튼")
        assertEquals(1, done.size)
    }

    @Test fun shortLineAlreadyOverIsTheJustEndedOne() {
        val r = ctl(); r.tapRepeat(4300, 5, 4000)
        assertEquals(RepeatMode.Sentence(1, 5, 0), r.mode)
    }

    @Test fun longSilenceBeforeLineDoesNotJumpFarBack() {
        val track = CueTrack(listOf(Cue(1000, 2000, "a"), Cue(40000, 43000, "b")), 0)
        val r = RepeatController({ track })
        assertNull(r.tapRepeat(41000, 5, 4000))
        assertEquals(RepeatMode.Sentence(1, 5, 0), r.mode)
    }

    @Test fun startingAnotherLoopCountsTheRunningOne() {
        val done = mutableListOf<RepeatMode>()
        val r = RepeatController({ null }).apply { onFinished = { done += it } }
        r.holdRepeat(10000, 12000, null)
        r.onTick(10100, 12000); r.onTick(11900, 11800); r.onTick(10000, 11900)
        r.holdRepeat(20000, 22000, null)
        assertEquals(1, done.size)
        r.onTick(20100, 22000); r.onTick(21900, 21800); r.onTick(20000, 21900)
        r.tapAb(20500, false)
        assertEquals(2, done.size)
    }
}
