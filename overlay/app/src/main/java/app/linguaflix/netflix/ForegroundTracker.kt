package app.linguaflix.netflix

/**
 * Whether [watched] (Netflix) is on screen, from usage events (activity resumed / paused / stopped).
 * Tracks each Netflix screen (activity class) separately: going from the list to the player reports
 * list PAUSED → player RESUMED → list STOPPED, and the late STOPPED must not hide us.
 * Shows again at once; hides only [hideAfterMs] after the last Netflix screen went away. Feeding the same
 * events again (overlapping queries) gives the same state.
 */
class ForegroundTracker(private val watched: String, private val hideAfterMs: Long = 700) {
    private var known = false
    private val resumed = mutableSetOf<String>()
    private var goneSince: Long? = null

    fun feed(pkg: String, className: String?, type: Int, atMs: Long) {
        if (pkg != watched) return
        known = true
        val screen = className ?: ""
        when (type) {
            RESUMED -> { resumed += screen; goneSince = null }
            PAUSED, STOPPED -> if (resumed.remove(screen) && resumed.isEmpty()) goneSince = atMs
        }
    }

    /** null = no event seen yet (don't hide). */
    fun visible(nowMs: Long): Boolean? {
        if (!known) return null
        if (resumed.isNotEmpty()) return true
        val since = goneSince ?: return false
        return nowMs - since < hideAfterMs
    }

    companion object {
        const val RESUMED = 1   // UsageEvents.Event.ACTIVITY_RESUMED
        const val PAUSED = 2    // ACTIVITY_PAUSED
        const val STOPPED = 23  // ACTIVITY_STOPPED
    }
}
