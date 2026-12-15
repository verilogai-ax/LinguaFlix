package app.linguaflix.netflix

/**
 * Whether one of the [watched] apps (Netflix, YouTube) is on screen, from usage events. Netflix's latest RESUMED/PAUSED decides:
 * moving between its screens is always "old PAUSED → new RESUMED" (the old screen's STOPPED comes later
 * and is ignored), so starting a video or opening another page never hides us. A device shutdown/startup
 * forgets a RESUMED that never got its PAUSED. Shows again at once; hides only [hideAfterMs] after the
 * pause. Feeding the same events again (overlapping queries) gives the same state.
 */
class ForegroundTracker(private val watched: Set<String>, private val hideAfterMs: Long = 700) {
    constructor(watched: String, hideAfterMs: Long = 700) : this(setOf(watched), hideAfterMs)

    private var known = false
    /** Watched apps whose latest event is RESUMED, most recent last. */
    private val resumed = LinkedHashSet<String>()
    private var goneSince: Long? = null

    /** The watched app in front (most recently resumed), if any. */
    val front: String? get() = resumed.lastOrNull()

    @Suppress("UNUSED_PARAMETER")
    fun feed(pkg: String, className: String?, type: Int, atMs: Long) {
        if (type == DEVICE_SHUTDOWN || type == DEVICE_STARTUP) { known = true; resumed.clear(); goneSince = null; return }
        if (pkg !in watched) return
        when (type) {
            RESUMED -> { known = true; resumed.remove(pkg); resumed.add(pkg); goneSince = null }
            PAUSED -> { known = true; if (resumed.remove(pkg) && resumed.isEmpty()) goneSince = atMs }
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
        const val RESUMED = 1          // UsageEvents.Event.ACTIVITY_RESUMED
        const val PAUSED = 2           // ACTIVITY_PAUSED
        const val STOPPED = 23         // ACTIVITY_STOPPED (ignored, see above)
        const val DEVICE_SHUTDOWN = 26
        const val DEVICE_STARTUP = 27
    }
}
