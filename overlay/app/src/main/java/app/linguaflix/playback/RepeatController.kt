package app.linguaflix.playback

import app.linguaflix.subtitle.CueTrack
import kotlin.math.abs

sealed interface RepeatMode {
    data object Off : RepeatMode
    /** [total] = repeats after the first play (null = forever); [played] = repeats already done. */
    data class Sentence(val index: Int, val total: Int?, val played: Int) : RepeatMode
    data class AbPending(val aMs: Long) : RepeatMode
    data class Ab(val aMs: Long, val bMs: Long) : RepeatMode
    /** "방금 N초 다시 듣기": loop [aMs, bMs] like a sentence, used when there is no subtitle. */
    data class Replay(val aMs: Long, val bMs: Long, val total: Int?, val played: Int) : RepeatMode
}

enum class Edge { A, B }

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

    /** One button: sentence repeat when a subtitle line has started, else replay the last [replayMs]. */
    fun tapRepeat(posMs: Long, total: Int?, replayMs: Long) {
        if (mode is RepeatMode.Sentence || mode is RepeatMode.Replay) { clear(); return }
        val track = trackProvider()
        val i = track?.lastStartedIndex(posMs) ?: -1
        // Long after a line ended (no dialogue, or past the file's end) the sentence is gone: replay instead.
        if (i >= 0 && posMs <= track!!.endMs(i) + jumpMs) { clear(); mode = RepeatMode.Sentence(i, total, 0); return }
        if (posMs < MIN_AB_MS) return
        clear()
        mode = RepeatMode.Replay(maxOf(0, posMs - replayMs), posMs, total, 0)
    }

    /** Fine-tune a loop edge; keeps A ≥ 0 and B − A ≥ 300ms. Only A-B and replay loops have editable edges. */
    fun nudge(edge: Edge, deltaMs: Long) {
        fun bounds(a: Long, b: Long): Pair<Long, Long> = when (edge) {
            Edge.A -> (a + deltaMs).coerceIn(0, maxOf(0, b - MIN_AB_MS)) to b
            Edge.B -> a to maxOf(b + deltaMs, a + MIN_AB_MS)
        }
        mode = when (val m = mode) {
            is RepeatMode.Ab -> bounds(m.aMs, m.bMs).let { (a, b) -> m.copy(aMs = a, bMs = b) }
            is RepeatMode.Replay -> bounds(m.aMs, m.bMs).let { (a, b) -> m.copy(aMs = a, bMs = b) }
            else -> m
        }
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
                loop(track.startMs(m.index), track.endMs(m.index), m.total, m.played, posMs, previousPosMs) {
                    mode = m.copy(played = m.played + 1)
                }
            }
            is RepeatMode.Replay -> loop(m.aMs, m.bMs, m.total, m.played, posMs, previousPosMs) {
                mode = m.copy(played = m.played + 1)
            }
            is RepeatMode.Ab -> if (posMs >= m.bMs - earlyMs) seek(m.aMs, posMs) else null
            else -> null
        }
    }

    /** Counted loop over [start, end] (sentence or replay). */
    private inline fun loop(start: Long, end: Long, total: Int?, played: Int, posMs: Long, previousPosMs: Long, countRepeat: () -> Unit): Long? {
        // Far outside the span means the user went elsewhere (even in small steps): let go.
        if (posMs > end + jumpMs || posMs < start - jumpMs) { clear(); return null }
        if (posMs < maxOf(end - earlyMs, start + MIN_PLAY_MS)) return null
        // Playing moves ~one tick at a time; a forward leap past the end is the user skipping on.
        if (posMs - previousPosMs > STEP_LEAP_MS) { clear(); return null }
        if (total != null && played >= total) { clear(); return null }
        countRepeat()
        return seek(start, posMs)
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
