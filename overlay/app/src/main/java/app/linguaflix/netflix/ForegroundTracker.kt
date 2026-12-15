package app.linguaflix.netflix

/**
 * Whether [watched] (Netflix) is on screen, from usage events. Netflix's latest RESUMED/PAUSED decides:
 * moving between its screens is always "old PAUSED → new RESUMED" (the old screen's STOPPED comes later
 * and is ignored), so starting a video or opening another page never hides us. A device shutdown/startup
 * forgets a RESUMED that never got its PAUSED. Shows again at once; hides only [hideAfterMs] after the
 * pause. Feeding the same events again (overlapping queries) gives the same state.
 */
class ForegroundTracker(private val watched: String, private val hideAfterMs: Long = 700) {
    private var known = false
    private var resumed = false
    private var goneSince: Long? = null

    @Suppress("UNUSED_PARAMETER")
    fun feed(pkg: String, className: String?, type: Int, atMs: Long) {
        if (type == DEVICE_SHUTDOWN || type == DEVICE_STARTUP) { known = true; resumed = false; goneSince = null; return }
        if (pkg != watched) return
        when (type) {
            RESUMED -> { known = true; resumed = true; goneSince = null }
            PAUSED -> { known = true; if (resumed) { resumed = false; goneSince = atMs } }
        }
    }

    /** null = no event seen yet (don't hide). */
    fun visible(nowMs: Long): Boolean? {
        if (!known) return null
        if (resumed) return true
        val since = goneSince ?: return false
        return nowMs - since < hideAfterMs
    }

    companion object {
        const val RESUMED = 1          // UsageEvents.Event.ACTIVITY_RESUMED
        const val PAUSED = 2           // ACTIVITY_PAUSED
        const val STOPPED = 23         // ACTIVITY_STOPPED (ignored, see above)
        const val DEVICE_SHUTDOWN = 26
        const val DEVICE_STARTUP = 27
    }
}
