package app.linguaflix.playback

import android.media.session.PlaybackState

object PlaybackMath {
    /** Media sessions report position at a moment; extrapolate to "now" while playing. */
    fun estimatePosition(reportedMs: Long, updateTimeMs: Long, speed: Float, nowMs: Long, playing: Boolean): Long =
        if (!playing) reportedMs else reportedMs + ((nowMs - updateTimeMs) * speed).toLong()

    fun seekTarget(currentMs: Long, deltaMs: Long, durationMs: Long): Long {
        val target = maxOf(currentMs + deltaMs, 0L)
        return if (durationMs > 0) minOf(target, durationMs) else target
    }

    fun supportsSeek(actions: Long): Boolean = actions and PlaybackState.ACTION_SEEK_TO != 0L

    /** "12:03.4" (or "1:02:03.0"): positions with tenths, for the repeat range and log. */
    fun formatTenths(ms: Long): String = "${format(ms)}.${(ms.coerceAtLeast(0) % 1000) / 100}"

    fun format(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
