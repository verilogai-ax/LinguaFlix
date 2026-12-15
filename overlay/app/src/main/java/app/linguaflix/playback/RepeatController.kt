package app.linguaflix.playback

import app.linguaflix.subtitle.CueTrack
import kotlin.math.abs

sealed interface RepeatMode {
    data object Off : RepeatMode
    /** [total] = repeats after the first play (null = forever); [played] = repeats already done. */
    data class Sentence(val index: Int, val total: Int?, val played: Int) : RepeatMode
    data class AbPending(val aMs: Long) : RepeatMode
    data class Ab(val aMs: Long, val bMs: Long) : RepeatMode
}

/**
 * Decides when to jump back for sentence and A-B repeat. Pure: the service feeds it the
 * position every tick and performs the returned seek.
 */
class RepeatController(
    private val trackProvider: () -> CueTrack?,
    private val earlyMs: Long = 150,
    private val jumpMs: Long = 2000,
) {
    var mode: RepeatMode = RepeatMode.Off
        private set

    /** Where we last asked Netflix to go; its reports can lag a few ticks behind a seek. */
    private var lastTarget: Long? = null
    private var seekFrom = 0L
    private var waitTicks = 0
    private var rawA = 0L

    fun clear() { mode = RepeatMode.Off; lastTarget = null; waitTicks = 0 }

    fun toggleSentence(posMs: Long, total: Int?) {
        if (mode is RepeatMode.Sentence) { clear(); return }
        val track = trackProvider() ?: return
        val i = track.lastStartedIndex(posMs)
        if (i < 0) return
        clear()
        mode = RepeatMode.Sentence(i, total, 0)
    }

    fun tapAb(posMs: Long, snapToSentence: Boolean) {
        when (mode) {
            is RepeatMode.AbPending -> {
                if (abs(posMs - rawA) < MIN_AB_MS) return
                val lo = minOf(rawA, posMs)
                val hi = maxOf(rawA, posMs)
                val track = if (snapToSentence) trackProvider() else null
                val a = track?.indexAt(lo)?.takeIf { it >= 0 }?.let(track::startMs) ?: lo
                val b = track?.indexAt(hi)?.takeIf { it >= 0 }?.let(track::endMs) ?: hi
                clear()
                mode = RepeatMode.Ab(a, b)
            }
            is RepeatMode.Ab -> clear()
            else -> {
                val track = if (snapToSentence) trackProvider() else null
                rawA = posMs
                clear()
                mode = RepeatMode.AbPending(track?.indexAt(posMs)?.takeIf { it >= 0 }?.let(track::startMs) ?: posMs)
            }
        }
    }

    /** Returns the position to seek to, or null to leave playback alone. */
    fun onTick(posMs: Long, previousPosMs: Long): Long? {
        val target = lastTarget
        val nearTarget = target != null && abs(posMs - target) <= TARGET_SLACK_MS
        if (abs(posMs - previousPosMs) > jumpMs && !nearTarget) { clear(); return null }
        if (target != null) {
            // Landed once the report is closer to the target than to where we jumped from;
            // stale reports must not count as another repeat. Give up waiting after a while
            // so a seek Netflix ignored is retried.
            val landed = abs(posMs - target) < abs(posMs - seekFrom)
            if (landed || ++waitTicks > MAX_WAIT_TICKS) { lastTarget = null; waitTicks = 0 } else return null
        }
        return when (val m = mode) {
            is RepeatMode.Sentence -> {
                val track = trackProvider() ?: run { clear(); return null }
                if (m.index >= track.size) { clear(); return null }
                val start = track.startMs(m.index)
                val end = track.endMs(m.index)
                // Far outside the sentence means the user went elsewhere (even in small steps): let go.
                if (posMs > end + jumpMs || posMs < start - jumpMs) { clear(); return null }
                if (posMs < maxOf(end - earlyMs, start + MIN_PLAY_MS)) return null
                // Playing moves ~one tick at a time; a forward leap past the end is the user skipping on.
                if (posMs - previousPosMs > STEP_LEAP_MS) { clear(); return null }
                if (m.total != null && m.played >= m.total) { clear(); return null }
                mode = m.copy(played = m.played + 1)
                seek(start, posMs)
            }
            is RepeatMode.Ab -> if (posMs >= m.bMs - earlyMs) seek(m.aMs, posMs) else null
            else -> null
        }
    }

    /** Tell the controller about a seek made by our own buttons so it is not taken for a user jump. */
    fun expectSeek(to: Long, from: Long) { lastTarget = to; seekFrom = from; waitTicks = 0 }

    private fun seek(to: Long, from: Long): Long { expectSeek(to, from); return to }

    private companion object {
        const val MIN_AB_MS = 300L
        const val TARGET_SLACK_MS = 1500L
        const val MAX_WAIT_TICKS = 25
        const val MIN_PLAY_MS = 300L
        const val STEP_LEAP_MS = 1000L
    }
}
