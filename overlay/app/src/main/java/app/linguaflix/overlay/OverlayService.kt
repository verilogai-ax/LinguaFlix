package app.linguaflix.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import app.linguaflix.data.SubtitleInstaller
import app.linguaflix.data.TitleStore
import app.linguaflix.netflix.NetflixSession
import app.linguaflix.netflix.SessionSnapshot
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.playback.PlaybackMath
import app.linguaflix.playback.RepeatController
import app.linguaflix.playback.RepeatMode
import app.linguaflix.subs.OpenSubtitlesClient
import app.linguaflix.subtitle.CueTrack
import app.linguaflix.ui.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** The study window over Netflix: glass band with the foreign subtitle and controls, plus a status line. */
class OverlayService : Service(), GlassBandView.Actions {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var wm: WindowManager
    private lateinit var session: NetflixSession
    private lateinit var settings: Settings
    private lateinit var store: TitleStore
    private lateinit var band: GlassBandView
    private lateinit var status: TextView
    private lateinit var bandParams: WindowManager.LayoutParams
    private lateinit var statusParams: WindowManager.LayoutParams

    private var track: CueTrack? = null
    private val repeat = RepeatController({ track })
    private var title: String? = null
    private var subtitleNote: String? = null
    private var loadJob: Job? = null
    private var snapshot = SessionSnapshot(found = false)
    private var previousPos: Long? = null
    private var syncPanel: SyncPanel? = null
    private var controlsShown = false

    private val tick = object : Runnable {
        override fun run() {
            onTick()
            handler.postDelayed(this, TICK_MS)
        }
    }
    private val autoHide = Runnable { if (syncPanel == null) setControlsVisible(false) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        wm = getSystemService(WindowManager::class.java)
        session = NetflixSession(this)
        settings = Settings(this)
        store = TitleStore(this)
        addWindows()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_RELOAD_SUBTITLE -> { title = null; subtitleNote = null }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        if (::band.isInitialized) runCatching { wm.removeView(band) }
        if (::status.isInitialized) runCatching { wm.removeView(status) }
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        relayout()
    }

    // ---- windows ----

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "학습 창", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, OverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("LinguaFlix 학습 창이 켜져 있어요")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .addAction(Notification.Action.Builder(null, "학습 창 끄기", stop).build())
            .build()
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    private fun overlayParams(touchable: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addWindows() {
        band = GlassBandView(this, this).apply { gravity = Gravity.CENTER }
        band.setSeekStep(settings.seekStepMs)
        bandParams = overlayParams(touchable = true).apply { gravity = Gravity.BOTTOM or Gravity.START }
        status = TextView(this).apply {
            setTextColor(Glass.MUTED); textSize = 13f
            setPadding(dp(24f), dp(20f), dp(24f), dp(8f))
            Glass.shadow(this)
            visibility = View.GONE
        }
        statusParams = overlayParams(touchable = false).apply { gravity = Gravity.TOP or Gravity.START }
        band.setOnTouchListener(BandTouch())
        wm.addView(status, statusParams)
        wm.addView(band, bandParams)
        relayout()
    }

    private fun screen() = wm.currentWindowMetrics.bounds
    private fun offsetKey(): String = if (screen().width() > screen().height()) "band_offset_land" else "band_offset_port"
    private fun prefs() = getSharedPreferences("band", Context.MODE_PRIVATE)

    private fun relayout(userOffset: Int = prefs().getInt(offsetKey(), 0)) {
        val s = screen()
        val b = BandLayout.compute(s.width(), s.height(), dp(MIN_BAND_DP), userOffset)
        band.minimumHeight = b.height
        bandParams.y = s.height() - (b.top + b.height)
        runCatching { wm.updateViewLayout(band, bandParams) }
    }

    private inner class BandTouch : View.OnTouchListener {
        private val slop = ViewConfiguration.get(this@OverlayService).scaledTouchSlop
        private var downY = 0f
        private var startOffset = 0
        private var dragging = false
        private var offset = 0

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; startOffset = prefs().getInt(offsetKey(), 0); dragging = false }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (e.rawY - downY).toInt()
                    if (!dragging && abs(dy) > slop) dragging = true
                    if (dragging) { offset = startOffset + dy; relayout(offset) }
                }
                MotionEvent.ACTION_UP -> if (dragging) {
                    // Store what BandLayout actually allowed, so later drags start from the clamped place.
                    val s = screen()
                    val base = BandLayout.compute(s.width(), s.height(), dp(MIN_BAND_DP))
                    val clamped = BandLayout.compute(s.width(), s.height(), dp(MIN_BAND_DP), offset)
                    prefs().edit().putInt(offsetKey(), clamped.top - base.top).apply()
                } else {
                    setControlsVisible(!controlsShown)
                }
            }
            return true
        }
    }

    private fun setControlsVisible(show: Boolean) {
        controlsShown = show
        handler.removeCallbacks(autoHide)
        for (v in listOf(band.controls, status)) {
            v.animate().cancel()
            if (show) {
                if (v.visibility != View.VISIBLE) { v.alpha = 0f; v.visibility = View.VISIBLE }
                v.animate().alpha(1f).setDuration(FADE_MS).start()
            } else {
                v.animate().alpha(0f).setDuration(FADE_MS).withEndAction { v.visibility = View.GONE }.start()
            }
        }
        if (show) handler.postDelayed(autoHide, AUTO_HIDE_MS)
    }

    private fun touched() { if (controlsShown) { handler.removeCallbacks(autoHide); handler.postDelayed(autoHide, AUTO_HIDE_MS) } }

    // ---- playback loop ----

    private fun onTick() {
        val s = session.snapshot()
        snapshot = s
        if (!s.found) {
            previousPos = null
            showMessage(if (s.permissionMissing) "알림 접근을 허용해 주세요 (LinguaFlix 앱에서)" else "넷플릭스에서 영상을 재생하세요")
            renderStatus()
            return
        }
        val t = s.title ?: UNTITLED
        if (t != title) loadTitle(t)

        val pos = s.positionMs
        repeat.onTick(pos, previousPos ?: pos)?.let { session.seekTo(it) }
        previousPos = pos

        val tr = track
        when {
            tr == null -> showMessage(subtitleNote ?: "⚙에서 자막을 골라 주세요")
            else -> {
                val i = tr.indexAt(pos)
                showSubtitle(if (i >= 0) tr.cue(i).text else "")
            }
        }
        band.setRepeat(repeat.mode)
        renderStatus()
    }

    private fun showSubtitle(text: String) {
        if (band.subtitle.textSize != sp(28f)) band.subtitle.textSize = 28f
        band.subtitle.setTextColor(Glass.TEXT)
        if (band.subtitle.text.toString() != text) band.subtitle.text = text
    }

    private fun showMessage(text: String) {
        band.subtitle.textSize = 16f
        band.subtitle.setTextColor(Glass.MUTED)
        if (band.subtitle.text.toString() != text) band.subtitle.text = text
    }

    private fun sp(v: Float) = v * resources.displayMetrics.scaledDensity

    private fun renderStatus() {
        val s = snapshot
        val lang = Settings.LANGS[settings.learnLang] ?: settings.learnLang
        val tr = track
        val text = when {
            !s.found -> "● 넷플릭스 연결 안 됨"
            tr == null -> "● 넷플릭스 연결됨 · ${lang} 자막 없음 · ${PlaybackMath.format(s.positionMs)}"
            else -> "● 넷플릭스 연결됨 · ${lang} 자막 · 싱크 ${formatOffset(tr.offsetMs)} · ${PlaybackMath.format(s.positionMs)}"
        }
        if (status.text.toString() != text) {
            status.text = android.text.SpannableString(text).apply {
                setSpan(android.text.style.ForegroundColorSpan(if (s.found) Glass.CONNECTED else Glass.MUTED), 0, 1, 0)
            }
        }
    }

    private fun formatOffset(ms: Long) = (if (ms >= 0) "+" else "−") + "%.1f초".format(abs(ms) / 1000.0)

    // ---- subtitles ----

    private fun loadTitle(newTitle: String) {
        title = newTitle
        track = null
        subtitleNote = null
        repeat.clear()
        loadJob?.cancel()
        loadJob = scope.launch {
            val lang = settings.learnLang
            val state = store.load(newTitle)
            val bytes = state?.let { withContext(Dispatchers.IO) { store.readSubtitle(it) } }
            if (state != null && bytes != null) {
                val cues = withContext(Dispatchers.Default) { SubtitleInstaller.parse(state.subtitleFile ?: "", bytes, state.lang) }
                track = CueTrack(cues, state.offsetMs)
                return@launch
            }
            autoFetch(newTitle, lang)
        }
    }

    /** No subtitle saved yet: take the most downloaded OpenSubtitles match, if a key is set. */
    private suspend fun autoFetch(forTitle: String, lang: String) {
        val key = settings.apiKey
        if (key == null || forTitle == UNTITLED) return
        subtitleNote = "자막 자동 검색 중…"
        try {
            val client = OpenSubtitlesClient(key)
            val best = client.search(forTitle, lang).firstOrNull()
            if (best == null) { subtitleNote = "자막을 찾지 못했어요 · ⚙ → 자막 바꾸기"; return }
            val bytes = client.download(best.fileId)
            val ok = withContext(Dispatchers.IO) { SubtitleInstaller.install(store, forTitle, lang, best.fileName, bytes) }
            if (!ok) { subtitleNote = "읽을 수 없는 자막 파일이에요 · ⚙ → 자막 바꾸기"; return }
            if (title == forTitle) { title = null } // reload from storage on the next tick
        } catch (e: app.linguaflix.subs.OpenSubtitlesException) {
            subtitleNote = app.linguaflix.subs.OpenSubtitlesApi.describeError(e.httpCode, hasKey = true)
        }
    }

    // ---- buttons ----

    private fun position() = snapshot.positionMs

    private fun seekBy(delta: Long) {
        touched()
        if (!snapshot.found) return
        val pos = position()
        val target = PlaybackMath.seekTarget(pos, delta, snapshot.durationMs)
        if (repeat.mode is RepeatMode.Sentence) repeat.clear()
        repeat.expectSeek(target, pos)
        session.seekTo(target)
    }

    private fun goToSentence(target: Long?) {
        touched()
        if (target == null || !snapshot.found) return
        val pos = position()
        if (repeat.mode is RepeatMode.Sentence) {
            // Repeat follows the user to the new sentence.
            repeat.clear()
            repeat.toggleSentence(target, settings.repeatTotal)
        }
        repeat.expectSeek(target, pos)
        session.seekTo(target)
    }

    override fun back() = seekBy(-settings.seekStepMs)
    override fun forward() = seekBy(settings.seekStepMs)
    override fun previousSentence() = goToSentence(track?.previousStart(position()))
    override fun nextSentence() = goToSentence(track?.nextStart(position()))

    override fun toggleRepeat() {
        touched()
        repeat.toggleSentence(position(), settings.repeatTotal)
        band.setRepeat(repeat.mode)
    }

    override fun tapAb() {
        touched()
        repeat.tapAb(position(), settings.abSnap)
        band.setRepeat(repeat.mode)
    }

    override fun openSync() {
        if (syncPanel != null) { closeSync(); return }
        handler.removeCallbacks(autoHide)
        val panel = SyncPanel(
            this,
            onNudge = { d -> track?.let { setOffset(it.offsetMs + d) } },
            onAlignNow = { track?.alignOffsetTo(position())?.let(::setOffset) },
            onChangeSubtitle = { closeSync(); openPicker() },
            onClose = { closeSync() },
        )
        panel.setOffset(track?.offsetMs ?: 0)
        syncPanel = panel
        band.syncPanel = panel
    }

    private fun closeSync() {
        syncPanel = null
        band.syncPanel = null
        touched()
        if (controlsShown) handler.postDelayed(autoHide, AUTO_HIDE_MS)
    }

    private fun setOffset(ms: Long) {
        val tr = track ?: return
        tr.offsetMs = ms
        syncPanel?.setOffset(ms)
        title?.let { store.saveOffset(it, ms) }
    }

    private fun openPicker() {
        val intent = Intent().setClassName(this, PICKER_CLASS)
            .putExtra(EXTRA_TITLE, title ?: snapshot.title ?: "")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
    }

    companion object {
        const val ACTION_RELOAD_SUBTITLE = "app.linguaflix.action.RELOAD_SUBTITLE"
        const val ACTION_STOP = "app.linguaflix.action.STOP"
        const val EXTRA_TITLE = "title"
        const val UNTITLED = "untitled"
        private const val PICKER_CLASS = "app.linguaflix.ui.SubtitlePickerActivity"
        private const val CHANNEL = "overlay"
        private const val TICK_MS = 100L
        private const val AUTO_HIDE_MS = 3000L
        private const val FADE_MS = 200L
        private const val MIN_BAND_DP = 96f
    }
}
