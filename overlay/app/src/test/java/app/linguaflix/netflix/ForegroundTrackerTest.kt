package app.linguaflix.netflix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundTrackerTest {
    private val nf = "com.netflix.mediaclient"
    private val launcher = "com.sec.android.app.launcher"
    private fun t() = ForegroundTracker(nf, hideAfterMs = 700)

    @Test fun unknownUntilAnEvent() { assertNull(t().visible(1000)) }

    @Test fun netflixResumedIsVisible() {
        val t = t(); t.feed(nf, "Main", ForegroundTracker.RESUMED, 1000)
        assertEquals(true, t.visible(1100))
    }

    @Test fun otherAppHidesAfterDelay() {
        val t = t(); t.feed(nf, "Main", ForegroundTracker.RESUMED, 1000)
        t.feed(nf, "Main", ForegroundTracker.PAUSED, 5000); t.feed(launcher, "Main", ForegroundTracker.RESUMED, 5050)
        assertEquals(true, t.visible(5500))
        assertEquals(false, t.visible(5800))
        t.feed(nf, "Main", ForegroundTracker.RESUMED, 9000)
        assertEquals(true, t.visible(9000))
    }

    @Test fun netflixInnerScreenChangeDoesNotFlicker() {
        val t = t(); t.feed(nf, "Main", ForegroundTracker.RESUMED, 1000)
        t.feed(nf, "Main", ForegroundTracker.PAUSED, 5000)
        assertEquals(true, t.visible(5300))
        t.feed(nf, "Main", ForegroundTracker.RESUMED, 5400)
        assertEquals(true, t.visible(7000))
    }

    @Test fun pausedThenStoppedNetflixHides() {
        val t = t(); t.feed(nf, "Main", ForegroundTracker.RESUMED, 1000)
        t.feed(nf, "Main", ForegroundTracker.PAUSED, 1900); t.feed(nf, "Main", ForegroundTracker.STOPPED, 2000)
        assertEquals(false, t.visible(3000))
    }

    @Test fun splitScreenKeepsNetflixVisible() {
        val t = t(); t.feed(nf, "Main", ForegroundTracker.RESUMED, 1000); t.feed("com.other", "Main", ForegroundTracker.RESUMED, 2000)
        assertEquals(true, t.visible(4000))
    }

    @Test fun startingAVideoKeepsVisibleWhenBrowseStopsLate() {
        val t = t()
        t.feed(nf, "Browse", ForegroundTracker.RESUMED, 1000)
        t.feed(nf, "Browse", ForegroundTracker.PAUSED, 5000)
        t.feed(nf, "Player", ForegroundTracker.RESUMED, 5100)
        t.feed(nf, "Browse", ForegroundTracker.STOPPED, 5600)
        assertEquals(true, t.visible(9000))
    }

    @Test fun replayingOverlappingEventsGivesSameState() {
        val t = t()
        val ev = listOf(Triple("Browse", ForegroundTracker.RESUMED, 1000L), Triple("Browse", ForegroundTracker.PAUSED, 5000L),
            Triple("Player", ForegroundTracker.RESUMED, 5100L))
        ev.forEach { t.feed(nf, it.first, it.second, it.third) }
        ev.drop(1).forEach { t.feed(nf, it.first, it.second, it.third) }
        assertEquals(true, t.visible(9000))
        t.feed(nf, "Player", ForegroundTracker.PAUSED, 9500); t.feed(nf, "Player", ForegroundTracker.PAUSED, 9500)
        assertEquals(false, t.visible(10500))
    }

    @Test fun sameScreenHandOffKeepsVisible() {
        val t = t()
        t.feed(nf, "Details", ForegroundTracker.RESUMED, 1000)
        t.feed(nf, "Details", ForegroundTracker.PAUSED, 5000)
        t.feed(nf, "Details", ForegroundTracker.RESUMED, 5100)   // a second Details page
        t.feed(nf, "Details", ForegroundTracker.STOPPED, 5600)   // the first one stops late
        assertEquals(true, t.visible(9000))
    }

    @Test fun resumedBeforeShutdownIsNotTrustedAfterIt() {
        val t = t()
        t.feed(nf, "Player", ForegroundTracker.RESUMED, 1000)
        t.feed("android", null, ForegroundTracker.DEVICE_SHUTDOWN, 2000)
        t.feed("android", null, ForegroundTracker.DEVICE_STARTUP, 60_000)
        assertEquals(false, t.visible(70_000))
    }
}
