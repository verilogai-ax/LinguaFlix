package app.linguaflix.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import app.linguaflix.netflix.MediaListener
import app.linguaflix.netflix.NETFLIX_PACKAGE
import app.linguaflix.overlay.Glass
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.overlay.OverlayService

/** Start screen: permissions, OpenSubtitles key, study settings, and "학습 시작". */
class MainActivity : AppCompatActivity() {
    private lateinit var settings: Settings
    private lateinit var notifState: TextView
    private lateinit var overlayState: TextView
    private lateinit var keyState: TextView
    private lateinit var usageState: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(28f), dp(20f), dp(28f))
        }
        fun add(v: View) = column.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14f) })

        add(Ui.title(this, "LinguaFlix", 26f))
        add(Ui.note(this, "넷플릭스 위에 외국어 자막과 반복 버튼을 띄워 공부해요. 넷플릭스의 한글 자막은 넷플릭스에서 켜 두세요."))

        // ① notification access
        notifState = Ui.title(this, "")
        add(Ui.card(this).apply {
            addView(Ui.title(this@MainActivity, "① 알림 접근"))
            addView(Ui.note(this@MainActivity, "넷플릭스의 재생 위치를 읽고 이동하는 데 필요해요. 허용 스위치가 회색이면: 설정 → 애플리케이션 → LinguaFlix → 오른쪽 위 ⋮ → \"제한된 설정 허용\" 후 다시 시도하세요."))
            addView(notifState)
            addView(Ui.button(this@MainActivity, "알림 접근 설정 열기") { openNotificationAccess() }, spaced())
        })

        // ② overlay
        overlayState = Ui.title(this, "")
        add(Ui.card(this).apply {
            addView(Ui.title(this@MainActivity, "② 다른 앱 위에 표시"))
            addView(Ui.note(this@MainActivity, "넷플릭스 위에 학습 창을 띄우는 데 필요해요."))
            addView(overlayState)
            addView(Ui.button(this@MainActivity, "다른 앱 위에 표시 설정 열기") {
                startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }, spaced())
        })

        // ③ usage access: hide the study window while Netflix is not on screen
        usageState = Ui.title(this, "")
        add(Ui.card(this).apply {
            addView(Ui.title(this@MainActivity, "③ 사용 정보 접근 (선택)"))
            addView(Ui.note(this@MainActivity, "넷플릭스가 화면에서 내려가면 학습 창을 숨기고, 다시 보이면 나타나게 해요. 목록에서 LinguaFlix를 찾아 허용하세요. 허용하지 않으면 학습 창이 계속 보여요."))
            addView(usageState)
            addView(Ui.button(this@MainActivity, "사용 정보 접근 설정 열기") {
                runCatching { startActivity(Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)) }
            }, spaced())
        })

        // ④ OpenSubtitles key
        keyState = Ui.title(this, "")
        val keyInput = EditText(this).apply {
            hint = "API 키 붙여넣기"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Glass.TEXT); setHintTextColor(Glass.MUTED)
        }
        add(Ui.card(this).apply {
            addView(Ui.title(this@MainActivity, "④ 자막 자동 검색 (OpenSubtitles)"))
            addView(Ui.note(this@MainActivity, "opensubtitles.com 무료 가입 → 프로필의 API consumers → 새로 만들기 → 키 복사. 키는 이 폰에만 저장돼요. 없으면 자막 파일을 직접 고르면 돼요."))
            addView(keyState)
            addView(keyInput, spaced())
            addView(Ui.button(this@MainActivity, "키 저장") {
                settings.apiKey = keyInput.text.toString()
                keyInput.setText("")
                refresh()
                Toast.makeText(this@MainActivity, if (settings.apiKey != null) "저장했어요" else "키를 지웠어요", Toast.LENGTH_SHORT).show()
            }, spaced())
        })

        // study settings
        add(Ui.card(this).apply {
            addView(Ui.title(this@MainActivity, "학습 설정"))
            val styles = Settings.REPEAT_STYLES.keys.toList()
            addView(Ui.note(this@MainActivity, "반복 방식 — 문장 단위: [반복]을 누르면 방금 끝난 문장(자막 파일 없으면 방금 N초) · 누르고 있기: 누른 순간부터 뗀 순간까지"))
            addView(Ui.choices(this@MainActivity, Settings.REPEAT_STYLES.values.toList(), styles.indexOf(settings.repeatStyle).coerceAtLeast(0)) { settings.repeatStyle = styles[it] })
            val langs = Settings.LANGS.keys.toList()
            addView(Ui.note(this@MainActivity, "학습 언어"))
            addView(Ui.choices(this@MainActivity, Settings.LANGS.values.toList(), langs.indexOf(settings.learnLang).coerceAtLeast(0)) { settings.learnLang = langs[it] })
            addView(Ui.note(this@MainActivity, "뒤로·앞으로 이동 간격"))
            addView(Ui.choices(this@MainActivity, Settings.SEEK_STEPS.map { "${it / 1000}초" }, Settings.SEEK_STEPS.indexOf(settings.seekStepMs).coerceAtLeast(0)) { settings.seekStepMs = Settings.SEEK_STEPS[it] })
            addView(Ui.note(this@MainActivity, "다시 듣기 길이 (자막이 없을 때 [반복])"))
            addView(Ui.choices(this@MainActivity, Settings.REPLAY_LENGTHS.map { "${it / 1000}초" }, Settings.REPLAY_LENGTHS.indexOf(settings.replayMs).coerceAtLeast(0)) { settings.replayMs = Settings.REPLAY_LENGTHS[it] })
            addView(Ui.note(this@MainActivity, "반복 횟수 (처음 재생 뒤)"))
            addView(Ui.choices(this@MainActivity, Settings.REPEAT_TOTALS.map { it?.let { n -> "${n}번" } ?: "무한" }, Settings.REPEAT_TOTALS.indexOf(settings.repeatTotal).coerceAtLeast(0)) { settings.repeatTotal = Settings.REPEAT_TOTALS[it] })
            addView(Switch(this@MainActivity).apply {
                text = "A–B 구간을 문장 경계에 맞추기"
                setTextColor(Glass.TEXT)
                isChecked = settings.abSnap
                setOnCheckedChangeListener { _, on -> settings.abSnap = on }
            }, spaced())
            addView(Switch(this@MainActivity).apply {
                text = "LinguaFlix 자막 화면에 보이기"
                setTextColor(Glass.TEXT)
                isChecked = settings.showSubtitle
                setOnCheckedChangeListener { _, on -> settings.showSubtitle = on }
            }, spaced())
        })

        add(Ui.button(this, "학습 시작", primary = true) { start() })
        add(Ui.button(this, "학습 창 끄기") {
            if (OverlayService.running) startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
        })

        add(Ui.button(this, "반복 기록 복사 (문제 알려 줄 때)") { copyLog() })

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(column) })

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun spaced() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10f) }

    private fun hasNotificationAccess() = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
    private fun hasOverlay() = AndroidSettings.canDrawOverlays(this)

    private fun refresh() {
        fun mark(view: TextView, ok: Boolean, okText: String, noText: String) {
            view.text = if (ok) "✓ $okText" else "• $noText"
            view.setTextColor(if (ok) Glass.CONNECTED else Glass.MUTED)
            view.setPadding(0, dp(8f), 0, 0)
        }
        mark(notifState, hasNotificationAccess(), "허용됨", "필요해요")
        mark(overlayState, hasOverlay(), "허용됨", "필요해요")
        mark(usageState, hasUsageAccess(), "허용됨", "허용 안 함 (학습 창이 항상 보여요)")
        mark(keyState, settings.apiKey != null, "키 저장됨", "키 없음 (자막 파일 직접 선택)")
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(android.app.AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName) == android.app.AppOpsManager.MODE_ALLOWED
    }

    private fun copyLog() {
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        val log = OverlayService.log.text().ifBlank { "(기록 없음)" }
        val clip = android.content.ClipData.newPlainText("LinguaFlix 반복 기록", "LinguaFlix $version\n$log")
        getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
        Toast.makeText(this, "반복 기록을 복사했어요 · 채팅에 붙여 넣어 주세요", Toast.LENGTH_SHORT).show()
    }

    private fun openNotificationAccess() {
        val detail = Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(AndroidSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, MediaListener::class.java).flattenToString())
        runCatching { startActivity(detail) }.onFailure { startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    private fun start() {
        when {
            !hasNotificationAccess() -> { Toast.makeText(this, "① 알림 접근을 먼저 허용해 주세요", Toast.LENGTH_LONG).show(); return }
            !hasOverlay() -> { Toast.makeText(this, "② 다른 앱 위에 표시를 먼저 허용해 주세요", Toast.LENGTH_LONG).show(); return }
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        val netflix = packageManager.getLaunchIntentForPackage(NETFLIX_PACKAGE)
        if (netflix != null) startActivity(netflix)
        else Toast.makeText(this, "넷플릭스 앱을 찾지 못했어요", Toast.LENGTH_LONG).show()
    }
}
