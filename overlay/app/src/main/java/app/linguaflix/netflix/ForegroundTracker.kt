package app.linguaflix.netflix

/**
 * Whether [watched] (Netflix) is on screen, from usage events (activity resumed / paused / stopped).
 * Shows again at once; hides only after [hideAfterMs], so Netflix's own screen changes don't flicker.
 */
class ForegroundTracker(private val watched: String, private val hideAfterMs: Long = 700) {
    private var known = false
    private var watchedResumed = false
    private var goneSince: Long? = null

    fun feed(pkg: String, type: Int, atMs: Long) {
        if (pkg != watched) return
        known = true
        when (type) {
            RESUMED -> { watchedResumed = true; goneSince = null }
            PAUSED, STOPPED -> if (watchedResumed) { watchedResumed = false; goneSince = atMs }
        }
    }

    /** null = no event seen yet (don't hide). */
    fun visible(nowMs: Long): Boolean? {
        if (!known) return null
        if (watchedResumed) return true
        val since = goneSince ?: return false
        return nowMs - since < hideAfterMs
    }

    companion object {
        const val RESUMED = 1   // UsageEvents.Event.ACTIVITY_RESUMED
        const val PAUSED = 2    // ACTIVITY_PAUSED
        const val STOPPED = 23  // ACTIVITY_STOPPED
    }
}
