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
        val t = t(); t.feed(nf, ForegroundTracker.RESUMED, 1000)
        assertEquals(true, t.visible(1100))
    }

    @Test fun otherAppHidesAfterDelay() {
        val t = t(); t.feed(nf, ForegroundTracker.RESUMED, 1000)
        t.feed(nf, ForegroundTracker.PAUSED, 5000); t.feed(launcher, ForegroundTracker.RESUMED, 5050)
        assertEquals(true, t.visible(5500))
        assertEquals(false, t.visible(5800))
        t.feed(nf, ForegroundTracker.RESUMED, 9000)
        assertEquals(true, t.visible(9000))
    }

    @Test fun netflixInnerScreenChangeDoesNotFlicker() {
        val t = t(); t.feed(nf, ForegroundTracker.RESUMED, 1000)
        t.feed(nf, ForegroundTracker.PAUSED, 5000)
        assertEquals(true, t.visible(5300))
        t.feed(nf, ForegroundTracker.RESUMED, 5400)
        assertEquals(true, t.visible(7000))
    }

    @Test fun stoppedNetflixHides() {
        val t = t(); t.feed(nf, ForegroundTracker.RESUMED, 1000); t.feed(nf, ForegroundTracker.STOPPED, 2000)
        assertEquals(false, t.visible(3000))
    }

    @Test fun splitScreenKeepsNetflixVisible() {
        val t = t(); t.feed(nf, ForegroundTracker.RESUMED, 1000); t.feed("com.other", ForegroundTracker.RESUMED, 2000)
        assertEquals(true, t.visible(4000))
    }
}
