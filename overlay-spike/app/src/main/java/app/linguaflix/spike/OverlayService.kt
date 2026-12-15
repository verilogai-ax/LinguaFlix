package app.linguaflix.spike

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Floating controls over the Netflix app: shows playback position, tries ±5s seeks, reports results. */
class OverlayService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var windowManager: WindowManager
    private lateinit var session: NetflixSession
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private var seekResult = "아직 안 해봄"
    private var everFound = false
    private var everSawPosition = false

    private val tick = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        windowManager = getSystemService(WindowManager::class.java)
        session = NetflixSession(this)
        addOverlay()
        handler.post(tick)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::root.isInitialized) windowManager.removeView(root)
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "떠 있는 학습 버튼", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("LinguaFlix 시험 실행 중")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun addOverlay() {
        val dp = resources.displayMetrics.density
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(200, 0, 0, 0)); cornerRadius = 16 * dp
            }
        }
        status = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f }
        val sample = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 20f; gravity = Gravity.CENTER
            text = "자막 표시 영역 (시험)\n字幕テスト · 字幕测试"
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun button(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { onClick() }
        }
        row.addView(button("⏪ 5초") { trySeek(-5_000) })
        row.addView(button("5초 ⏩") { trySeek(5_000) })
        row.addView(button("결과 복사") { copyReport() })
        row.addView(button("닫기") { stopSelf() })
        root.addView(status)
        root.addView(sample)
        root.addView(row)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = (24 * dp).toInt(); y = (120 * dp).toInt() }

        // Drag the panel by its status text.
        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
        status.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; touchX = e.rawX; touchY = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - touchX).toInt()
                    params.y = startY + (e.rawY - touchY).toInt()
                    windowManager.updateViewLayout(root, params)
                }
            }
            true
        }
        windowManager.addView(root, params)
    }

    @SuppressLint("SetTextI18n")
    private fun render() {
        val s = session.snapshot()
        if (s.found) everFound = true
        if (s.found && s.positionMs > 0) everSawPosition = true
        status.text = if (!s.found) {
            "넷플릭스 재생 정보: 없음\n(넷플릭스에서 영상을 재생하세요)"
        } else {
            "넷플릭스: ${if (s.playing) "재생 중" else "멈춤"} · ${PlaybackMath.format(s.positionMs)}" +
                (if (s.durationMs > 0) " / ${PlaybackMath.format(s.durationMs)}" else "") +
                "\n외부 이동 지원: ${if (s.canSeek) "예" else "아니오"} · 이동 시험: $seekResult"
        }
    }

    private fun trySeek(deltaMs: Long) {
        val (controller, _) = session.controller()
        val before = session.snapshot()
        if (controller == null || !before.found) {
            seekResult = "실패 (넷플릭스 재생 정보 없음)"
            return
        }
        val target = PlaybackMath.seekTarget(before.positionMs, deltaMs, before.durationMs)
        try {
            controller.transportControls.seekTo(target)
        } catch (e: Exception) {
            seekResult = "실패 (오류: ${e.javaClass.simpleName})"
            return
        }
        seekResult = "확인 중…"
        handler.postDelayed({
            val after = session.snapshot().positionMs
            seekResult = if (kotlin.math.abs(after - target) < 2_000) {
                "성공 (${PlaybackMath.format(target)})"
            } else {
                "실패 (목표 ${PlaybackMath.format(target)}, 실제 ${PlaybackMath.format(after)})"
            }
        }, 1_500)
    }

    private fun copyReport() {
        val s = session.snapshot()
        val actions = session.controller().first?.playbackState?.actions
        val report = listOf(
            "LinguaFlix 시험 진단 (spike-0.1)",
            "넷플릭스 재생 정보: ${if (s.found) "있음" else "없음"} (한 번이라도 찾음: ${if (everFound) "예" else "아니오"})",
            "재생 위치 읽기: ${if (everSawPosition) "성공" else "아직 못 읽음"} · 현재 ${PlaybackMath.format(s.positionMs)}" +
                " / 길이 ${PlaybackMath.format(s.durationMs)}",
            "외부 이동 지원 표시: ${if (s.canSeek) "예" else "아니오"} (actions=0x${java.lang.Long.toHexString(actions ?: 0)})",
            "이동 시험: $seekResult",
            "제목: ${s.title ?: "없음"}",
            "활성 미디어 앱: ${s.packages.joinToString().ifEmpty { "없음" }}",
        ).joinToString("\n")
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LinguaFlix 시험", report))
        Toast.makeText(this, "진단 결과를 복사했어요", Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val CHANNEL = "overlay"
    }
}
