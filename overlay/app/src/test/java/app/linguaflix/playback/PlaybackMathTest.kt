package app.linguaflix.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMathTest {
    @Test
    fun estimatesPositionWhilePlaying() {
        // reported 10s at t=1000, playing at 1x, now t=3500 -> 12.5s
        assertEquals(12_500L, PlaybackMath.estimatePosition(10_000, 1_000, 1f, 3_500, playing = true))
    }

    @Test
    fun pausedPositionDoesNotAdvance() {
        assertEquals(10_000L, PlaybackMath.estimatePosition(10_000, 1_000, 1f, 9_000, playing = false))
    }

    @Test
    fun seekTargetClampsAtZeroAndKnownDuration() {
        assertEquals(0L, PlaybackMath.seekTarget(3_000, -5_000, 60_000))
        assertEquals(60_000L, PlaybackMath.seekTarget(58_000, 5_000, 60_000))
        assertEquals(15_000L, PlaybackMath.seekTarget(10_000, 5_000, 0)) // unknown duration
    }

    @Test
    fun seekSupportReadFromActions() {
        assertTrue(PlaybackMath.supportsSeek(android.media.session.PlaybackState.ACTION_SEEK_TO or 4L))
        assertFalse(PlaybackMath.supportsSeek(4L))
    }

    @Test
    fun formatsTime() {
        assertEquals("1:02:03", PlaybackMath.format(3_723_000))
        assertEquals("0:05", PlaybackMath.format(5_400))
    }
    @Test fun formatTenths() { org.junit.Assert.assertEquals("12:03.4", PlaybackMath.formatTenths(723_450)); org.junit.Assert.assertEquals("1:02:03.0", PlaybackMath.formatTenths(3_723_000)) }
}
