package app.linguaflix.netflix

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import app.linguaflix.playback.PlaybackMath

const val NETFLIX_PACKAGE = "com.netflix.mediaclient"
const val YOUTUBE_PACKAGE = "com.google.android.youtube"
/** The video apps LinguaFlix works over; the study window hides over every other app. */
val VIDEO_APPS: Set<String> = setOf(NETFLIX_PACKAGE, YOUTUBE_PACKAGE)

data class SessionSnapshot(
    val found: Boolean,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val canSeek: Boolean = false,
    val title: String? = null,
    val permissionMissing: Boolean = false,
    val app: String? = null,
)

/** Reads and controls the Netflix or YouTube media session (needs notification access). */
class NetflixSession(context: Context) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaListener::class.java)

    private var permissionMissing = false

    /** The video app on screen (from usage events); its session wins when both apps have one. */
    var preferred: String? = null

    private fun controller(): MediaController? = try {
        permissionMissing = false
        val sessions = manager.getActiveSessions(listener).filter { it.packageName in VIDEO_APPS }
        sessions.firstOrNull { it.packageName == preferred }
            ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.firstOrNull()
    } catch (e: SecurityException) {
        permissionMissing = true
        null
    }

    fun snapshot(): SessionSnapshot {
        val c = controller() ?: return SessionSnapshot(found = false, permissionMissing = permissionMissing)
        val state = c.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val pos = if (state == null) 0 else PlaybackMath.estimatePosition(
            state.position, state.lastPositionUpdateTime, state.playbackSpeed, SystemClock.elapsedRealtime(), playing,
        )
        val meta = c.metadata
        return SessionSnapshot(
            found = true,
            app = c.packageName,
            playing = playing,
            positionMs = pos,
            durationMs = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            canSeek = state != null && PlaybackMath.supportsSeek(state.actions),
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() },
        )
    }

    fun seekTo(ms: Long): Boolean = runCatching { controller()?.transportControls?.seekTo(ms) != null }.getOrDefault(false)
    fun pause() { runCatching { controller()?.transportControls?.pause() } }
    fun play() { runCatching { controller()?.transportControls?.play() } }
}
