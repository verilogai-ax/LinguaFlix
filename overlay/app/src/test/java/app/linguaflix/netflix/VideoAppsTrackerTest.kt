package app.linguaflix.netflix

import app.linguaflix.netflix.ForegroundTracker.Companion.PAUSED
import app.linguaflix.netflix.ForegroundTracker.Companion.RESUMED
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoAppsTrackerTest {
    private val nf = NETFLIX_PACKAGE
    private val yt = YOUTUBE_PACKAGE
    private val chrome = "com.android.chrome"
    private fun t() = ForegroundTracker(VIDEO_APPS, hideAfterMs = 700)

    @Test fun youtubeShowsLikeNetflix() {
        val t = t(); t.feed(yt, "Watch", RESUMED, 1000)
        assertEquals(true, t.visible(1100)); assertEquals(yt, t.front)
    }

    @Test fun otherAppHides() {
        val t = t(); t.feed(yt, "Watch", RESUMED, 1000)
        t.feed(yt, "Watch", PAUSED, 2000); t.feed(chrome, "Main", RESUMED, 2050)
        assertEquals(false, t.visible(3000)); assertEquals(null, t.front)
    }

    @Test fun switchingNetflixToYoutubeStaysVisibleAndFollowsTheFrontApp() {
        val t = t(); t.feed(nf, "Player", RESUMED, 1000)
        t.feed(nf, "Player", PAUSED, 2000); t.feed(yt, "Watch", RESUMED, 2100)
        assertEquals(true, t.visible(2000 + 5000)); assertEquals(yt, t.front)
    }

    @Test fun lateNetflixPauseAfterYoutubeResumedKeepsYoutube() {
        val t = t(); t.feed(nf, "Player", RESUMED, 1000)
        t.feed(yt, "Watch", RESUMED, 2000); t.feed(nf, "Player", PAUSED, 2010)
        assertEquals(true, t.visible(9000)); assertEquals(yt, t.front)
    }
}
