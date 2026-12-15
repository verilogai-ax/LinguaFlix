package app.linguaflix.subtitle

/** Cues on the screen's timeline: screen time = cue time + [offsetMs]. Cues are sorted by start. */
class CueTrack(cues: List<Cue>, var offsetMs: Long = 0) {
    private val cues = cues.sortedBy { it.startMs }
    val size: Int get() = cues.size

    fun cue(i: Int): Cue = cues[i]
    fun startMs(i: Int): Long = (cues[i].startMs + offsetMs).coerceAtLeast(0)
    fun endMs(i: Int): Long = (cues[i].endMs + offsetMs).coerceAtLeast(0)

    /** Last cue whose start is at or before [posMs], or -1 (binary search). */
    fun lastStartedIndex(posMs: Long): Int {
        var lo = 0
        var hi = cues.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (startMs(mid) <= posMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }

    fun indexAt(posMs: Long): Int {
        // Overlapping cues are rare; check a few earlier ones so a long cue is still found.
        val last = lastStartedIndex(posMs)
        for (i in last downTo maxOf(0, last - 3)) if (posMs < endMs(i)) return i
        return -1
    }

    fun nextStart(posMs: Long): Long? {
        val i = lastStartedIndex(posMs) + 1
        return if (i < cues.size) startMs(i) else null
    }

    fun previousStart(posMs: Long): Long? {
        val i = lastStartedIndex(posMs)
        if (i < 0) return null
        return if (posMs - startMs(i) > RESTART_WINDOW_MS || i == 0) startMs(i) else startMs(i - 1)
    }

    /** "The sentence I hear now starts here": offset that puts the nearest shown cue start at [posMs]. */
    fun alignOffsetTo(posMs: Long): Long? {
        if (cues.isEmpty()) return null
        val i = lastStartedIndex(posMs)
        val best = listOf(i, i + 1).filter { it in cues.indices }
            .minByOrNull { kotlin.math.abs(startMs(it) - posMs) } ?: 0
        return posMs - cues[best].startMs
    }

    private companion object { const val RESTART_WINDOW_MS = 1000L }
}
