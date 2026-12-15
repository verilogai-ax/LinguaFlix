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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.linguaflix.notes.DocxWriter
import app.linguaflix.notes.StudyNoteFile
import app.linguaflix.notes.StudyNotes
import androidx.core.app.NotificationManagerCompat
import app.linguaflix.netflix.MediaListener
import app.linguaflix.netflix.NETFLIX_PACKAGE
import app.linguaflix.overlay.Glass
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.overlay.OverlayService

/** Start screen: permissions, OpenSubtitles key, study settings, and "학습 시작". */
class MainActivity : AppCompatActivity() {
    private companion object { const val DOCX_MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document" }

    private lateinit var settings: Settings
    private lateinit var notifState: TextView
    private lateinit var overlayState: TextView
    private lateinit var keyState: TextView
    private lateinit var usageState: TextView
    private lateinit var notesState: TextView
    private val exportDocx = registerForActivityResult(ActivityResultContracts.CreateDocument(DOCX_MIME)) { uri -> uri?.let(::writeDocx) }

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
        add(Ui.note(this, "넷플릭스·유튜브 위에 외국어 자막과 반복 버튼을 띄워 공부해요. 넷플릭스의 한글 자막은 넷플릭스에서 켜 두세요."))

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
            addView(Ui.note(this@MainActivity, "학습 창은 넷플릭스·유튜브 위에서만 보이고, 다른 앱으로 가면 숨어요. 목록에서 LinguaFlix를 찾아 허용하세요. 허용하지 않으면 넷플릭스·유튜브가 재생 정보를 갖고 있는 동안 (다른 앱 위에서도) 보일 수 있어요."))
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
            addView(Ui.note(this@MainActivity, "반복 방식 (오른쪽 아래 [반복] 버튼)\n· 문장 단위: 누르면 지금 문장을 반복해요. 새 문장이 시작되고 1.5초 안에 누르면 방금 끝난 문장을 반복해요. 자막 파일이 없으면 방금 N초를 반복해요.\n· 누르고 있기: 누른 순간부터 뗀 순간까지를 반복해요. 짧게 누르면 반복을 멈춰요."))
            addView(Ui.choices(this@MainActivity, Settings.REPEAT_STYLES.values.toList(), styles.indexOf(settings.repeatStyle).coerceAtLeast(0)) { settings.repeatStyle = styles[it] })
            val langs = Settings.LANGS.keys.toList()
            addView(Ui.note(this@MainActivity, "학습 언어"))
            addView(Ui.choices(this@MainActivity, Settings.LANGS.values.toList(), langs.indexOf(settings.learnLang).coerceAtLeast(0)) { settings.learnLang = langs[it] })
            val sizes = Settings.SUBTITLE_SIZES.keys.toList()
            addView(Ui.note(this@MainActivity, "자막 글자 크기 (넷플릭스 위 ⋯ → 조절 아이콘에서도 바꿀 수 있어요)"))
            addView(Ui.choices(this@MainActivity, Settings.SUBTITLE_SIZES.values.toList(),
                sizes.indices.minByOrNull { kotlin.math.abs(sizes[it] - settings.subtitleSizeSp) } ?: 1) { settings.subtitleSizeSp = sizes[it] })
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

        // collected sentences → Word
        notesState = Ui.title(this, "")
        add(Ui.card(this).apply {
            addView(Ui.title(this@MainActivity, "5번 반복한 문장 → Word"))
            addView(Ui.note(this@MainActivity, "앱을 쓰기 시작한 뒤 [반복]·누르고 있기로 반복한 횟수를 문장마다 더해 두고, 합쳐서 5번 이상인 문장만 Word 문서로 내보내요 (A–B 구간 반복은 세지 않아요). 넷플릭스 위 ⋯ → 종이 모양 아이콘으로도 내보낼 수 있어요. 자막 파일이 있으면 문장과 한국어 번역(준비돼 있을 때)이, 없으면 시간 구간이 들어가요."))
            addView(notesState)
            addView(Ui.button(this@MainActivity, "Word 문서로 내보내기 (.docx)", primary = true) { startExport() }, spaced())
            addView(Ui.button(this@MainActivity, "모은 문장 비우기") { confirmClearNotes() }, spaced())
        })

        add(Ui.button(this, "반복 기록 복사 (문제 알려 줄 때)") { copyLog() })

        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(column) })

        // Only a fresh launch from the overlay button, not a restore or a relaunch from Recents.
        if (savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) handleExportRequest()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExportRequest()
    }

    /** The overlay's 문서 button opens this screen straight into the Word export. */
    private fun handleExportRequest() {
        if (intent?.getBooleanExtra(OverlayService.EXTRA_EXPORT_NOTES, false) != true) return
        intent.removeExtra(OverlayService.EXTRA_EXPORT_NOTES)
        startExport()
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
        val all = StudyNoteFile(this).load()
        val ready = StudyNotes.forExport(all).size
        mark(notesState, ready > 0, "5번 이상 반복한 문장 ${ready}개 (모은 문장 ${all.size}개)", "아직 5번 반복한 문장이 없어요 (모은 문장 ${all.size}개)")
        mark(keyState, settings.apiKey != null, "키 저장됨", "키 없음 (자막 파일 직접 선택)")
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(android.app.AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName) == android.app.AppOpsManager.MODE_ALLOWED
    }

    private fun startExport() {
        if (StudyNotes.forExport(StudyNoteFile(this).load()).isEmpty()) { Toast.makeText(this, "아직 5번 반복한 문장이 없어요", Toast.LENGTH_LONG).show(); return }
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.KOREA).format(java.util.Date())
        runCatching { exportDocx.launch("LinguaFlix-문장-$day.docx") }
            .onFailure { Toast.makeText(this, "파일 저장 화면을 열지 못했어요", Toast.LENGTH_LONG).show() }
    }

    private fun writeDocx(uri: Uri) {
        val ok = runCatching {
            val bytes = DocxWriter.build(StudyNotes.forExport(StudyNoteFile(this).load()), System.currentTimeMillis())
            val out = runCatching { contentResolver.openOutputStream(uri, "wt") }.getOrNull() ?: contentResolver.openOutputStream(uri, "w")
            out!!.use { it.write(bytes) }
        }.isSuccess
        Toast.makeText(this, if (ok) "Word 문서로 저장했어요" else "저장하지 못했어요", Toast.LENGTH_LONG).show()
    }

    private fun confirmClearNotes() {
        AlertDialog.Builder(this)
            .setMessage("모은 문장을 모두 지울까요? (내보낸 Word 파일은 그대로예요)")
            .setPositiveButton("지우기") { _, _ -> StudyNoteFile(this).clear(); refresh() }
            .setNegativeButton("취소", null)
            .show()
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
