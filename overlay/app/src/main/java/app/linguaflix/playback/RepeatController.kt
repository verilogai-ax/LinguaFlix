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
    private val log: RepeatLog? = null,
) {
    var mode: RepeatMode = RepeatMode.Off
        private set

    /** Where we last asked Netflix to go; its reports can lag a few ticks behind a seek. */
    private var lastTarget: Long? = null
    private var seekFrom = 0L
    private var waitTicks = 0
    private var rawA = 0L

    fun clear() { mode = RepeatMode.Off; lastTarget = null; waitTicks = 0; approachFrom = null }

    /**
     * Netflix lands a seek on a nearby earlier point (keyframe), often seconds before the target. After such a
     * landing we are playing towards the loop's start from here: not the user leaving the span.
     */
    private var approachFrom: Long? = null

    /** Called when a sentence/replay loop ends after at least one repeat (any reason), with its last state. */
    var onFinished: ((RepeatMode) -> Unit)? = null

    fun release(posMs: Long, reason: String) {
        val m = mode
        if (m != RepeatMode.Off) log?.add(posMs, "해제: $reason")
        clear()
        val done = when (m) {
            is RepeatMode.Sentence -> m.played >= 1
            is RepeatMode.Replay -> m.played >= 1
            else -> false
        }
        if (done) onFinished?.invoke(m)
    }

    fun toggleSentence(posMs: Long, total: Int?) {
        if (mode is RepeatMode.Sentence) { clear(); return }
        val track = trackProvider() ?: return
        val i = track.lastStartedIndex(posMs)
        if (i < 0) return
        clear()
        mode = RepeatMode.Sentence(i, total, 0)
    }

    /**
     * One button. Sentence repeat when a subtitle line is current; within [JUST_ENDED_MS] of a new line the
     * line that just ended is meant, and we jump back to it now (returned seek target). Else replay [replayMs].
     */
    fun tapRepeat(posMs: Long, total: Int?, replayMs: Long): Long? {
        if (mode is RepeatMode.Sentence || mode is RepeatMode.Replay) { release(posMs, "버튼"); return null }
        val track = trackProvider()
        var i = track?.lastStartedIndex(posMs) ?: -1
        // Just into a new line (and the previous one ended moments before it): the previous line is meant.
        // A line that is already over (pos past its end) is itself the one that just ended.
        if (track != null && i > 0 && posMs <= track.endMs(i) && posMs - track.startMs(i) <= JUST_ENDED_MS &&
            track.startMs(i) - track.endMs(i - 1) <= JUST_ENDED_GAP_MS) {
            i -= 1
            clear()
            mode = RepeatMode.Sentence(i, total, 0)
            log?.add(posMs, "문장 반복 (방금 끝난 문장 ${PlaybackMath.formatTenths(track.startMs(i))} → ${PlaybackMath.formatTenths(track.endMs(i))})")
            return seek(track.startMs(i), posMs)
        }
        // Long after a line ended (no dialogue, or past the file's end) the sentence is gone: replay instead.
        if (track != null && i >= 0 && posMs <= track.endMs(i) + jumpMs) {
            clear(); mode = RepeatMode.Sentence(i, total, 0)
            log?.add(posMs, "문장 반복 (${PlaybackMath.formatTenths(track.startMs(i))} → ${PlaybackMath.formatTenths(track.endMs(i))})")
            return null
        }
        if (posMs < MIN_AB_MS) return null
        clear()
        mode = RepeatMode.Replay(maxOf(0, posMs - replayMs), posMs, total, 0)
        log?.add(posMs, "다시 듣기 ${replayMs / 1000}초")
        return null
    }

    /** "누르고 있기": the span the user held the button over becomes the loop; jump to its start now. */
    fun holdRepeat(pressMs: Long, releaseMs: Long, total: Int?): Long? {
        if (releaseMs - pressMs < MIN_AB_MS) { log?.add(releaseMs, "누르고 있기 무시 (${releaseMs - pressMs}ms)"); return null }
        release(releaseMs, "새 구간")
        mode = RepeatMode.Replay(pressMs, releaseMs, total, 0)
        log?.add(releaseMs, "누르고 있기 구간 ${PlaybackMath.formatTenths(pressMs)} → ${PlaybackMath.formatTenths(releaseMs)}")
        return seek(pressMs, releaseMs)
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
                release(posMs, "A–B 시작")
                mode = RepeatMode.AbPending(track?.indexAt(posMs)?.takeIf { it >= 0 }?.let(track::startMs) ?: posMs)
            }
        }
    }

    /** Returns the position to seek to, or null to leave playback alone. */
    fun onTick(posMs: Long, previousPosMs: Long): Long? {
        val target = lastTarget
        val nearTarget = target != null && posMs >= target - EARLY_LAND_MS && posMs <= target + TARGET_SLACK_MS
        if (abs(posMs - previousPosMs) > jumpMs && !nearTarget) {
            release(posMs, "사용자 이동 (${PlaybackMath.formatTenths(previousPosMs)} → ${PlaybackMath.formatTenths(posMs)})"); return null
        }
        if (target != null) {
            // Landed once the report is closer to the target than to where we jumped from;
            // stale reports must not count as another repeat. Give up waiting after a while
            // so a seek Netflix ignored is retried.
            val landed = abs(posMs - target) < abs(posMs - seekFrom)
            if (landed) {
                lastTarget = null; waitTicks = 0
                if (posMs < target - TARGET_SLACK_MS) {
                    approachFrom = posMs
                    log?.add(posMs, "넷플릭스가 ${PlaybackMath.formatTenths(target - posMs)}초 앞에 도착 · 이어서 재생")
                }
            }
            else if (++waitTicks > MAX_WAIT_TICKS) {
                log?.add(posMs, "이동이 반영되지 않음 (목표 ${PlaybackMath.formatTenths(target)}) · 다시 시도")
                lastTarget = null; waitTicks = 0
            } else return null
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
        val approach = approachFrom
        if (approach != null && (posMs >= start || posMs < approach - APPROACH_SLACK_MS)) approachFrom = null
        if (approachFrom != null && posMs < start) return null  // still playing up to the start after an early landing
        if (posMs > end + jumpMs || posMs < start - jumpMs) { release(posMs, "구간 밖"); return null }
        if (posMs < maxOf(end - earlyMs, start + MIN_PLAY_MS)) return null
        // Playing moves ~one tick at a time; a forward leap past the end is the user skipping on.
        if (posMs - previousPosMs > STEP_LEAP_MS) { release(posMs, "앞으로 건너뜀 (${posMs - previousPosMs}ms)"); return null }
        if (total != null && played >= total) { release(posMs, "횟수 끝 ($played/$total)"); return null }
        countRepeat()
        return seek(start, posMs)
    }

    /** Tell the controller about a seek made by our own buttons so it is not taken for a user jump. */
    fun expectSeek(to: Long, from: Long) { lastTarget = to; seekFrom = from; waitTicks = 0 }

    private fun seek(to: Long, from: Long): Long { expectSeek(to, from); log?.add(from, "이동 → ${PlaybackMath.formatTenths(to)}"); return to }

    private companion object {
        const val MIN_AB_MS = 300L
        const val TARGET_SLACK_MS = 1500L
        /** How far before the target a seek of ours may land (Netflix keyframes). */
        const val EARLY_LAND_MS = 6000L
        const val APPROACH_SLACK_MS = 300L
        const val MAX_WAIT_TICKS = 25
        const val MIN_PLAY_MS = 300L
        const val STEP_LEAP_MS = 1000L
        const val JUST_ENDED_MS = 1500L
        const val JUST_ENDED_GAP_MS = 3000L
    }
}
