package app.linguaflix.spike

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock

const val NETFLIX_PACKAGE = "com.netflix.mediaclient"

data class SessionSnapshot(
    val found: Boolean,
    val packages: List<String>,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val canSeek: Boolean = false,
    val title: String? = null,
)

class NetflixSession(private val context: Context) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaListener::class.java)

    fun controller(): Pair<MediaController?, List<String>> {
        val sessions = try {
            manager.getActiveSessions(listener)
        } catch (e: SecurityException) {
            return null to listOf("알림 접근 권한 없음")
        }
        return sessions.firstOrNull { it.packageName == NETFLIX_PACKAGE } to sessions.map { it.packageName }
    }

    fun snapshot(): SessionSnapshot {
        val (c, packages) = controller()
        if (c == null) return SessionSnapshot(found = false, packages = packages)
        val state = c.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val pos = if (state == null) 0 else PlaybackMath.estimatePosition(
            state.position, state.lastPositionUpdateTime, state.playbackSpeed, SystemClock.elapsedRealtime(), playing,
        )
        val meta = c.metadata
        return SessionSnapshot(
            found = true,
            packages = packages,
            playing = playing,
            positionMs = pos,
            durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            canSeek = state != null && PlaybackMath.supportsSeek(state.actions),
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE),
        )
    }
}
