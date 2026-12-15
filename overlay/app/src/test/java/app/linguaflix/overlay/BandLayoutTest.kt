package app.linguaflix.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BandLayoutTest {
    @Test fun unfoldedLandscapeUsesBottomLetterbox() = assertEquals(Band(top = 700, height = 160, overVideo = false), BandLayout.compute(960, 860, minBandPx = 120))
    @Test fun coverScreenOverlaysVideoBottom() = assertEquals(Band(top = 1080 - 200, height = 200, overVideo = true), BandLayout.compute(2520, 1080, minBandPx = 200))
    @Test fun userOffsetIsClampedOnScreen() { assertEquals(860 - 160, BandLayout.compute(960, 860, 120, userOffsetPx = 500).top); assertEquals(0, BandLayout.compute(960, 860, 120, userOffsetPx = -5000).top) }
    @Test fun portraitUsesBandBelowVideo() { val b = BandLayout.compute(1080, 2340, 200); assertFalse(b.overVideo); assertEquals((2340 + 1080 * 9 / 16) / 2, b.top) }
}
