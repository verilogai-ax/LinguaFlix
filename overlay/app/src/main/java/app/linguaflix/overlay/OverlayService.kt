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
import app.linguaflix.playback.Edge
import app.linguaflix.playback.RepeatMode
import app.linguaflix.playback.RepeatLog
import app.linguaflix.notes.StudyNoteFile
import app.linguaflix.notes.StudyNotes
import app.linguaflix.netflix.ForegroundTracker
import app.linguaflix.netflix.VIDEO_APPS
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import app.linguaflix.translate.LineTranslator
import app.linguaflix.translate.MlKitTranslator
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
class OverlayService : Service(), GlassBandView.Actions, StudyDock.Actions {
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
    private lateinit var dock: StudyDock
    private lateinit var dockParams: WindowManager.LayoutParams
    private var bandTouchable: Boolean? = null
    private var notFoundTicks = 0
    private var shownSeekStep = 0L
    /** While the subtitle picker is up, keep the band off it (until a subtitle arrives or time runs out). */
    private var pickerOpenUntil = 0L

    private var track: CueTrack? = null
    private val repeat = RepeatController({ track }, log = log)
    private var holdStartPos: Long? = null
    private var stoppedOnPress = false
    private var destroying = false
    private lateinit var notes: StudyNoteFile
    private var shownStyle: String? = null

    // Netflix on screen? (usage events; without that permission we always show)
    private val foreground = ForegroundTracker(VIDEO_APPS)
    private var usageQueriedTo = 0L
    private var lastUsagePoll = 0L
    private var hiddenForApp = false
    private var title: String? = null
    /** The title last loaded (kept when [title] is reset to reload the subtitle). */
    private var loadedTitle: String? = null
    private var loadJob: Job? = null
    private var snapshot = SessionSnapshot(found = false)
    private var previousPos: Long? = null
    private var syncPanel: SyncPanel? = null
    private var controlsShown = false
    private var trackLang = "en"
    private var translatorPreparing = false
    private var translateFailNoticed = false

    // Korean translation (ML Kit, on the phone)
    private var mlKit: MlKitTranslator? = null
    private var lines: LineTranslator? = null
    private var translatorLang: String? = null
    private var translatorReady = false
    private val inFlight = mutableSetOf<String>()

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
        if (!android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
        running = true
        wm = getSystemService(WindowManager::class.java)
        session = NetflixSession(this)
        settings = Settings(this)
        trackLang = settings.learnLang
        store = TitleStore(this)
        notes = StudyNoteFile(this)
        repeat.onFinished = { m -> collect(m) }
        addWindows()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_RELOAD_SUBTITLE -> { title = null; pickerOpenUntil = 0 }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        if (::notes.isInitialized) { destroying = true; repeat.release(snapshot.positionMs, "학습 창 끔") }
        val engine = mlKit
        mlKit = null
        engine?.close()
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        if (::band.isInitialized) runCatching { wm.removeView(band) }
        if (::status.isInitialized) runCatching { wm.removeView(status) }
        if (::dock.isInitialized) runCatching { wm.removeView(dock) }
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
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        // Android 12+ only lets touches pass through another app's overlay if it is at most 80% opaque.
        if (!touchable) alpha = PASS_THROUGH_ALPHA
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addWindows() {
        band = GlassBandView(this, this)
        bandParams = overlayParams(touchable = false).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        band.setOnClickListener { setControlsVisible(false) }
        band.subtitle.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom -> if (bottom - top != oldBottom - oldTop) relayout() }

        status = TextView(this).apply {
            setTextColor(Glass.MUTED); textSize = 13f
            setPadding(dp(24f), dp(20f), dp(24f), dp(8f))
            Glass.shadow(this)
            visibility = View.GONE
        }
        statusParams = overlayParams(touchable = false).apply { gravity = Gravity.TOP or Gravity.START }

        // The dock is the only always-touchable spot: [반복] [A–B] [한] [⋯]; ⋯ tap = all controls, drag = move.
        dock = StudyDock(this, this).apply { visibility = View.GONE }
        dock.setTranslate(settings.translateOn, busy = false)
        band.setSubtitleShown(settings.showSubtitle)
        // Right edge, vertically centred: clear of the player's own bottom bar (seek bar, episodes, audio & subtitles).
        dockParams = overlayParams(touchable = true).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; x = dp(DOCK_MARGIN_DP) }
        dock.more.setOnTouchListener(HandleTouch())
        dock.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) relayout() }

        runCatching {
            wm.addView(status, statusParams)
            wm.addView(band, bandParams)
            wm.addView(dock, dockParams)
        }.onFailure { stopSelf(); return }
        relayout()
    }

    private var shownSubtitleSp = 0
    private var shownSubtitleOn = true

    private fun applySubtitleSize() {
        shownSubtitleSp = settings.subtitleSizeSp
        band.subtitle.textSize = shownSubtitleSp.toFloat()
        band.post { relayout() }
    }

    private fun screen() = wm.currentWindowMetrics.bounds
    private fun offsetKey(): String = if (screen().width() > screen().height()) "band_offset_land" else "band_offset_port"
    private fun prefs() = getSharedPreferences("band", Context.MODE_PRIVATE)

    /** Centres the subtitle in the band area (letterbox or video bottom); controls grow the window upward. */
    private fun relayout(userOffset: Int = prefs().getInt(offsetKey(), 0)) {
        if (!::band.isInitialized) return
        val s = screen()
        val b = BandLayout.compute(s.width(), s.height(), dp(MIN_BAND_DP), userOffset)
        val below = s.height() - (b.top + b.height)
        // The dock is a column on the right; the subtitle stays centred at the bottom and keeps clear of it.
        val dockW = if (::dock.isInitialized && dock.width > 0) dock.width else dp(DOCK_DP)
        band.subtitle.maxWidth = maxOf(dp(200f), s.width() - 2 * (dockW + dp(DOCK_MARGIN_DP + 8f)))
        val textBlock = band.subtitle.height + band.paddingTop + band.paddingBottom
        val y = below + maxOf(0, (b.height - textBlock) / 2)
        if (bandParams.y != y) { bandParams.y = y; runCatching { wm.updateViewLayout(band, bandParams) } }
    }

    private fun setBandTouchable(on: Boolean) {
        if (bandTouchable == on) return
        bandTouchable = on
        val notTouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        bandParams.flags = if (on) bandParams.flags and notTouchable.inv() else bandParams.flags or notTouchable
        bandParams.alpha = if (on) 1f else PASS_THROUGH_ALPHA
        runCatching { wm.updateViewLayout(band, bandParams) }
    }

    private inner class HandleTouch : View.OnTouchListener {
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
        updateTouchability()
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

    /** The band takes touches only while its buttons are out, or while it offers "자막 고르기". */
    private fun updateTouchability() = setBandTouchable(
        band.visibility == View.VISIBLE && (controlsShown || syncPanel != null),
    )

    private fun touched() { if (controlsShown) { handler.removeCallbacks(autoHide); handler.postDelayed(autoHide, AUTO_HIDE_MS) } }

    // ---- playback loop ----

    private fun onTick() {
        val s = session.snapshot()
        snapshot = s
        if (!netflixOnScreen()) {
            // Netflix went to the background: hide everything; repeat keeps its state for when it comes back.
            if (!hiddenForApp) {
                hiddenForApp = true
                if (controlsShown) setControlsVisible(false)
                if (syncPanel != null) closeSync()
                band.visibility = View.GONE; dock.visibility = View.GONE; status.visibility = View.GONE
                updateTouchability()
            }
            if (s.found) { repeat.onTick(s.positionMs, previousPos ?: s.positionMs)?.let { session.seekTo(it) }; previousPos = s.positionMs }
            return
        }
        hiddenForApp = false
        if (!s.found) {
            // Out of Netflix: get out of the way of whatever app is in front.
            previousPos = null
            if (controlsShown) setControlsVisible(false)
            if (syncPanel != null) closeSync()
            dock.visibility = View.GONE
            notFoundTicks++
            showMessage(if (s.permissionMissing) "알림 접근을 허용해 주세요 (LinguaFlix 앱에서)" else "넷플릭스나 유튜브에서 영상을 재생하세요")
            band.visibility = if (notFoundTicks * TICK_MS < NOT_FOUND_MESSAGE_MS) View.VISIBLE else View.INVISIBLE
            updateTouchability()
            renderStatus()
            return
        }
        notFoundTicks = 0
        val pickerUp = android.os.SystemClock.uptimeMillis() < pickerOpenUntil
        band.visibility = if (pickerUp) View.INVISIBLE else View.VISIBLE
        dock.visibility = if (pickerUp) View.GONE else View.VISIBLE
        if (settings.subtitleSizeSp != shownSubtitleSp) applySubtitleSize()
        if (settings.showSubtitle != shownSubtitleOn) { shownSubtitleOn = settings.showSubtitle; band.setSubtitleShown(shownSubtitleOn) }
        if (settings.seekStepMs != shownSeekStep) { shownSeekStep = settings.seekStepMs; band.setSeekStep(shownSeekStep); dock.setSeekStep(shownSeekStep) }
        if (settings.repeatStyle != shownStyle) { shownStyle = settings.repeatStyle; dock.setHoldStyle(shownStyle == "hold") }
        val t = s.title ?: UNTITLED
        if (t != title) loadTitle(t, if (title == null && t == loadedTitle) "자막 다시 불러옴" else "작품 바뀜")

        val pos = s.positionMs
        repeat.onTick(pos, previousPos ?: pos)?.let { session.seekTo(it) }
        previousPos = pos

        val tr = track
        when {
            // No LinguaFlix subtitle: show nothing (Netflix's own subtitle is used). Pick one via ⋯ → ⚙.
            tr == null || !settings.showSubtitle -> showSubtitle("")
            else -> {
                val i = tr.indexAt(pos)
                showSubtitle(if (i >= 0) translated(tr.cue(i).text) else "")
            }
        }
        band.setRepeat(repeat.mode, settings.repeatTotal)
        dock.setRepeat(repeat.mode, settings.repeatTotal)
        dock.setRange(rangeText())
        // [한] translates LinguaFlix's own subtitle only (Netflix's text can't be read), so hide it without one.
        dock.setTranslateVisible(track != null && settings.showSubtitle)
        dock.setSentenceButtonsVisible(track != null)
        updateTouchability()
        renderStatus()
    }

    // ---- translation ----

    /** The line to show: its Korean translation when [한] is on and ready, else the original (translation starts). */
    private fun translated(line: String): String {
        if (!settings.translateOn) return line
        if (translatorLang != trackLang) prepareTranslator()
        val lt = lines ?: return line
        if (!translatorReady) return line
        lt.cached(line)?.let { return it }
        if (lt.canTry(line) && inFlight.add(line)) {
            scope.launch {
                runCatching { lt.translate(line) }.onFailure { e ->
                    if (e !is kotlinx.coroutines.CancellationException && !translateFailNoticed) {
                        translateFailNoticed = true
                        toast("번역에 실패했어요 (${e.message ?: e.javaClass.simpleName}) · 잠시 뒤 다시 시도해요")
                    }
                }
                inFlight.remove(line)
            }
        }
        return line
    }

    private fun prepareTranslator() {
        mlKit?.close()
        val lang = trackLang
        val engine = MlKitTranslator(lang)
        mlKit = engine
        lines = LineTranslator({ engine.translate(it) })
        translatorLang = lang
        translatorReady = false
        translatorPreparing = true
        inFlight.clear()
        dock.setTranslate(on = true, busy = true)
        // Only mention the download when it actually takes a while (first time).
        val slowNote = Runnable { toast("한국어 번역 준비 중… (처음 한 번 약 30MB)") }
        handler.postDelayed(slowNote, 1500)
        scope.launch {
            try {
                engine.prepare()
                handler.removeCallbacks(slowNote)
                if (mlKit === engine) {
                    translatorReady = true; translatorPreparing = false
                    dock.setTranslate(on = settings.translateOn, busy = false)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                handler.removeCallbacks(slowNote)
                throw e
            } catch (e: Exception) {
                handler.removeCallbacks(slowNote)
                if (mlKit !== engine) return@launch
                translatorPreparing = false
                if (!settings.translateOn) { translatorLang = null; return@launch }
                settings.translateOn = false
                translatorLang = null
                dock.setTranslate(on = false, busy = false)
                toast("번역을 준비하지 못했어요 · 인터넷 확인 후 [한]을 다시 눌러 주세요")
            }
        }
    }

    private fun toast(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()

    // ---- dock ----

    override fun dockRepeat() {
        if (!snapshot.found) return
        val pos = freshPosition()
        repeat.tapRepeat(pos, settings.repeatTotal, settings.replayMs)?.let { session.seekTo(it) }
        if (repeat.mode is RepeatMode.Replay) {
            dock.showNudge()
            if (track == null && !settings.replayHintShown) {
                settings.replayHintShown = true
                toast("자막 파일이 있으면 방금 끝난 문장을 정확히 반복해요 (⋯ → ⚙ → 자막 바꾸기)")
            }
        }
        refreshRepeatViews()
    }

    override fun dockHoldStart() {
        holdStartPos = if (snapshot.found) freshPosition() else null
        // A running loop would keep jumping back during the hold: end (and count) it first.
        stoppedOnPress = false
        holdStartPos?.let { p ->
            if (repeat.mode is RepeatMode.Sentence || repeat.mode is RepeatMode.Replay) { repeat.release(p, "누르고 있기"); stoppedOnPress = true }
        }
        refreshRepeatViews()
    }

    override fun dockHoldEnd(heldMs: Long) {
        val press = holdStartPos
        holdStartPos = null
        // heldMs < 0: the system took the touch away (cancel) — no loop, no hint.
        if (press == null || heldMs < 0 || !snapshot.found) { refreshRepeatViews(); return }
        if (heldMs < HOLD_MIN_MS) {
            // A short tap stops a running loop (already ended on press); otherwise explain the gesture.
            if (!stoppedOnPress) toast("누르고 있다가 문장이 끝나면 떼세요")
            refreshRepeatViews(); return
        }
        val target = repeat.holdRepeat(press, freshPosition(), settings.repeatTotal)
        if (target != null) { session.seekTo(target); dock.showNudge() }
        else toast("구간을 잡지 못했어요 · 재생 중에 다시 눌러 주세요")
        refreshRepeatViews()
    }

    private fun refreshRepeatViews() {
        dock.setRepeat(repeat.mode, settings.repeatTotal); band.setRepeat(repeat.mode, settings.repeatTotal); dock.setRange(rangeText())
    }

    /** "12:03.4 → 12:07.4 · 2/5" for what is being repeated, null when nothing is. */
    private fun rangeText(): String? {
        fun t(ms: Long) = PlaybackMath.formatTenths(ms)
        fun n(played: Int, total: Int?) = "$played/${total ?: "∞"}"
        return when (val m = repeat.mode) {
            is RepeatMode.Sentence -> track?.takeIf { m.index < it.size }?.let { "${t(it.startMs(m.index))} → ${t(it.endMs(m.index))} · ${n(m.played, m.total)}" }
            is RepeatMode.Replay -> "${t(m.aMs)} → ${t(m.bMs)} · ${n(m.played, m.total)}"
            is RepeatMode.Ab -> "A–B ${t(m.aMs)} → ${t(m.bMs)}"
            is RepeatMode.AbPending -> "A ${t(m.aMs)} → …"
            else -> null
        }
    }

    private fun freshPosition(): Long {
        val s = session.snapshot()
        if (s.found) snapshot = s
        return snapshot.positionMs
    }

    // ---- collected sentences (Word export in the app) ----

    /** Every finished loop adds its repeats to the sentence; 5+ in total go into the Word export. */
    private fun collect(m: RepeatMode) {
        val workTitle = title ?: snapshot.title ?: UNTITLED
        val note = StudyNotes.fromLoop(m, track, workTitle, { lines?.cached(it) }, System.currentTimeMillis()) ?: return
        if (destroying) { runCatching { notes.add(note) }; return }  // closing: small file, write now
        scope.launch {
            val total = withContext(Dispatchers.IO) { runCatching { notes.add(note) }.getOrNull() } ?: return@launch
            // Tell once, when the sentence first reaches the export threshold.
            if (total >= StudyNotes.EXPORT_MIN_REPEATS && total - note.repeats < StudyNotes.EXPORT_MIN_REPEATS) {
                android.widget.Toast.makeText(this@OverlayService, "✓ ${StudyNotes.EXPORT_MIN_REPEATS}번 반복한 문장으로 모았어요 (⋯ → 종이 모양 아이콘으로 Word 내보내기)", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ---- Netflix on screen ----

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }

    /**
     * True while Netflix or YouTube is on screen, from usage events (no event yet → true).
     * Without usage access we can't see the screen: show only while one of them has a media session.
     */
    private fun appName(pkg: String?) = if (pkg == app.linguaflix.netflix.YOUTUBE_PACKAGE) "유튜브" else "넷플릭스"

    private fun netflixOnScreen(): Boolean {
        val now = System.currentTimeMillis()
        if (!hasUsageAccessCached(now)) return snapshot.found
        if (now - lastUsagePoll >= USAGE_POLL_MS) {
            lastUsagePoll = now
            val usm = getSystemService(UsageStatsManager::class.java)
            // Overlap the windows: events are recorded a little late. Replaying them gives the same state.
            val from = if (usageQueriedTo == 0L) now - USAGE_LOOKBACK_MS else usageQueriedTo - USAGE_OVERLAP_MS
            runCatching {
                val events = usm.queryEvents(from, now)
                val e = UsageEvents.Event()
                while (events.hasNextEvent()) {
                    events.getNextEvent(e)
                    foreground.feed(e.packageName, e.className, e.eventType, e.timeStamp)
                }
                usageQueriedTo = now  // only after a successful query, so a failure doesn't skip events
            }
        }
        session.preferred = foreground.front
        return foreground.visible(now) != false
    }

    private var usageAccess = false
    private var usageAccessCheckedAt = 0L

    private fun hasUsageAccessCached(now: Long): Boolean {
        if (now - usageAccessCheckedAt >= USAGE_ACCESS_RECHECK_MS) { usageAccessCheckedAt = now; usageAccess = hasUsageAccess() }
        return usageAccess
    }

    override fun dockBack() = back()
    override fun dockForward() = forward()
    override fun dockPrevSentence() = previousSentence()
    override fun dockNextSentence() = nextSentence()

    override fun dockAb() {
        repeat.tapAb(position(), settings.abSnap)
        if (repeat.mode is RepeatMode.Ab) dock.showNudge()
        dock.setRepeat(repeat.mode, settings.repeatTotal); band.setRepeat(repeat.mode, settings.repeatTotal)
    }

    override fun dockAbClear() {
        if (repeat.mode is RepeatMode.Ab || repeat.mode is RepeatMode.AbPending) repeat.clear()
        dock.setRepeat(repeat.mode, settings.repeatTotal); band.setRepeat(repeat.mode, settings.repeatTotal)
    }

    override fun dockNudge(edge: Edge, deltaMs: Long) {
        repeat.nudge(edge, deltaMs)
        dock.setRepeat(repeat.mode, settings.repeatTotal)
    }

    override fun dockTranslate() {
        if (track == null) { toast("[한]은 LinguaFlix 자막을 번역해요. 넷플릭스 자막은 넷플릭스의 '음성 및 자막'에서 한국어로 바꿔 주세요."); return }
        val on = !settings.translateOn
        settings.translateOn = on
        if (on) {
            // Prepare now only if a subtitle is loaded (right language); otherwise on the first line shown.
            if (track != null && (translatorLang != trackLang || (!translatorReady && !translatorPreparing))) prepareTranslator()
            dock.setTranslate(on = true, busy = translatorPreparing)
        } else {
            dock.setTranslate(on = false, busy = false)
        }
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
            !s.found -> "● 넷플릭스·유튜브 연결 안 됨"
            tr == null -> "● ${appName(s.app)} 연결됨 · ${lang} 자막 없음 · ${PlaybackMath.format(s.positionMs)}"
            else -> "● ${appName(s.app)} 연결됨 · ${lang} 자막 · 싱크 ${formatOffset(tr.offsetMs)} · ${PlaybackMath.format(s.positionMs)}"
        }
        if (status.text.toString() != text) {
            status.text = android.text.SpannableString(text).apply {
                setSpan(android.text.style.ForegroundColorSpan(if (s.found) Glass.CONNECTED else Glass.MUTED), 0, 1, 0)
            }
        }
    }

    private fun formatOffset(ms: Long) = (if (ms >= 0) "+" else "−") + "%.1f초".format(abs(ms) / 1000.0)

    // ---- subtitles ----

    private fun loadTitle(newTitle: String, reason: String) {
        // Count a loop that was running (collected under the old title and cue) before switching.
        repeat.release(previousPos ?: snapshot.positionMs, reason)
        loadedTitle = newTitle
        if (newTitle != UNTITLED) settings.lastTitle = newTitle
        repeat.clear()
        title = newTitle
        track = null
        loadJob?.cancel()
        loadJob = scope.launch {
            val state = store.load(newTitle) ?: return@launch
            val cues = withContext(Dispatchers.IO) {
                runCatching { store.readSubtitle(state)?.let { SubtitleInstaller.parse(state.subtitleFile ?: "", it, state.lang) } }.getOrNull()
            } ?: return@launch
            if (title == newTitle) { trackLang = state.lang; track = CueTrack(cues, state.offsetMs) }
        }
    }

    // ---- buttons ----

    private fun position() = snapshot.positionMs

    private fun seekBy(delta: Long) {
        touched()
        if (!snapshot.found) return
        val pos = position()
        val target = PlaybackMath.seekTarget(pos, delta, snapshot.durationMs)
        if (repeat.mode is RepeatMode.Sentence || repeat.mode is RepeatMode.Replay) repeat.release(pos, "이동 버튼")
        repeat.expectSeek(target, pos)
        session.seekTo(target)
    }

    private fun goToSentence(target: Long?) {
        touched()
        if (target == null || !snapshot.found) return
        val pos = position()
        if (repeat.mode is RepeatMode.Replay) repeat.release(pos, "문장 이동")
        if (repeat.mode is RepeatMode.Sentence) {
            // Repeat follows the user to the new sentence (the repeats so far count for the old one).
            repeat.release(pos, "문장 이동")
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
        dockRepeat()
    }

    override fun tapAb() {
        touched()
        dockAb()
    }

    /** 문서 button: open the app's save dialog for the Word file of sentences repeated 5+ times. */
    override fun exportNotes() {
        setControlsVisible(false)
        val intent = Intent().setClassName(this, "app.linguaflix.ui.MainActivity")
            .putExtra(EXTRA_EXPORT_NOTES, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        runCatching { startActivity(intent) }
    }

    /** ✕ in the full controls: close the study window (the app can start it again). */
    override fun closeOverlay() {
        toast("학습 창을 껐어요 · 다시 켜려면 LinguaFlix 앱에서 '학습 시작'")
        stopSelf()
    }

    override fun openSubtitles() { setControlsVisible(false); openPicker() }
    override fun dockSubtitles() = openPicker()

    override fun toggleSubtitle() {
        touched()
        settings.showSubtitle = !settings.showSubtitle
        band.setSubtitleShown(settings.showSubtitle)
        toast(if (settings.showSubtitle) "LinguaFlix 자막 켬" else "LinguaFlix 자막 끔 (반복은 그대로 돼요)")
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
            onTextSize = { dir ->
                settings.subtitleSizeSp += dir * Settings.SUBTITLE_SP_STEP
                syncPanel?.setTextSize(settings.subtitleSizeSp)
                applySubtitleSize()
            },
        )
        panel.setOffset(track?.offsetMs ?: 0)
        panel.setTextSize(settings.subtitleSizeSp)
        syncPanel = panel
        band.syncPanel = panel
        updateTouchability()
    }

    private fun closeSync() {
        syncPanel = null
        band.syncPanel = null
        updateTouchability()
        touched()
        if (controlsShown) handler.postDelayed(autoHide, AUTO_HIDE_MS)
    }

    private fun setOffset(ms: Long) {
        val tr = track ?: return
        tr.offsetMs = ms
        syncPanel?.setOffset(ms)
        title?.let { store.saveOffset(it, ms) }
    }

    /** Search happens in the picker (it searches by itself when opened); the user picks the file. */
    private fun openPicker() {
        setControlsVisible(false)
        pickerOpenUntil = android.os.SystemClock.uptimeMillis() + PICKER_GRACE_MS
        band.visibility = View.INVISIBLE
        dock.visibility = View.GONE
        updateTouchability()
        val intent = Intent().setClassName(this, PICKER_CLASS)
            .putExtra(EXTRA_TITLE, title ?: snapshot.title ?: "")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
    }

    companion object {
        /** Repeat decisions, for "반복 기록 복사" on the start screen. */
        val log = RepeatLog()
        private const val HOLD_MIN_MS = 300L
        private const val USAGE_POLL_MS = 500L
        private const val USAGE_ACCESS_RECHECK_MS = 2000L
        private const val USAGE_OVERLAP_MS = 3000L
        private const val USAGE_LOOKBACK_MS = 6 * 60 * 60 * 1000L
        const val ACTION_RELOAD_SUBTITLE = "app.linguaflix.action.RELOAD_SUBTITLE"
        const val ACTION_STOP = "app.linguaflix.action.STOP"
        const val EXTRA_TITLE = "title"
        const val EXTRA_EXPORT_NOTES = "export_notes"
        const val UNTITLED = "untitled"
        @Volatile var running = false
            private set
        private const val PASS_THROUGH_ALPHA = 0.8f
        private const val DOCK_DP = 56f
        private const val DOCK_MARGIN_DP = 8f
        private const val NOT_FOUND_MESSAGE_MS = 5000L
        private const val PICKER_GRACE_MS = 60_000L
        private const val PICKER_CLASS = "app.linguaflix.ui.SubtitlePickerActivity"
        private const val CHANNEL = "overlay"
        private const val TICK_MS = 100L
        private const val AUTO_HIDE_MS = 3000L
        private const val FADE_MS = 200L
        private const val MIN_BAND_DP = 96f
    }
}
