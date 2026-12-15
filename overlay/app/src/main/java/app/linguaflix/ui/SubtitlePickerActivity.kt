package app.linguaflix.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.linguaflix.data.SubtitleInstaller
import app.linguaflix.subtitle.SubtitleFile
import app.linguaflix.data.TitleStore
import app.linguaflix.overlay.Glass
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.overlay.OverlayService
import app.linguaflix.subs.OpenSubtitlesApi
import app.linguaflix.subs.OpenSubtitlesClient
import app.linguaflix.subs.OpenSubtitlesException
import app.linguaflix.subs.QuerySuggestion
import app.linguaflix.subs.SubtitleResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dialog over Netflix: search OpenSubtitles for this title, or pick a subtitle file (SRT, VTT, SMI, also zipped). */
class SubtitlePickerActivity : AppCompatActivity() {
    private val scope = MainScope()
    private lateinit var settings: Settings
    private lateinit var store: TitleStore
    private lateinit var title: String
    private lateinit var message: TextView
    private lateinit var progress: ProgressBar
    private lateinit var results: LinearLayout

    private val pickFile = registerForActivityResult(SubtitleImport.OpenInDownloads()) { uri -> uri?.let(::installFromFile) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        store = TitleStore(this)
        title = intent.getStringExtra(OverlayService.EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: OverlayService.UNTITLED
        val lang = Settings.LANGS[settings.learnLang] ?: settings.learnLang

        val query = EditText(this).apply {
            setText(QuerySuggestion.suggest(store.loadQuery(title), store.lastQuery(), title))
            hint = "작품 이름 (예: The Glory S01E03)"
            setTextColor(Glass.TEXT); setHintTextColor(Glass.MUTED)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> search(text.toString()); true }
        }
        message = Ui.note(this, "")
        progress = ProgressBar(this).apply { visibility = View.GONE }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
            val ctx = this@SubtitlePickerActivity
            // Header: which title, what it has now, and a close button.
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                addView(Ui.title(ctx, "$lang 자막 넣기", 18f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(Ui.button(ctx, "닫기") { finish() })
            })
            val current = store.load(title)?.takeIf { it.subtitleFile != null }?.let { "지금 자막: ${PickerText.shortName(it.sourceName?.takeIf { n -> !n.startsWith("msf:") } ?: "있음")}" } ?: "지금 자막: 없음"
            addView(Ui.note(ctx, "${PickerText.titleLine(title)}\n$current"))

            // 1) A file already downloaded: one big button that opens the Download folder.
            addView(Ui.button(ctx, "다운로드 폴더에서 자막 파일 고르기", primary = true) { pickFile.launch(arrayOf("*/*")) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14f) })
            addView(Ui.note(ctx, "SRT·VTT·SMI, ZIP도 돼요. 내 파일·브라우저에서 공유 → 'LinguaFlix 자막 넣기'로도 넣을 수 있어요."))

            // 2) Search OpenSubtitles (only with a key).
            addView(Ui.title(ctx, "인터넷에서 찾기 (OpenSubtitles)", 15f).apply { setPadding(0, dp(18f), 0, 0) })
            if (settings.apiKey == null) {
                addView(Ui.note(ctx, "LinguaFlix 앱의 ④ OpenSubtitles 키를 넣으면 여기서 바로 검색해서 받을 수 있어요."))
            } else {
                addView(Ui.note(ctx, "영어 제목 + S01E01로 찾으면 잘 나와요 (예: Kota Factory S03E03)"))
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(query, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    addView(Ui.button(ctx, "검색") { search(query.text.toString()) })
                })
            }
            addView(progress)
            addView(message)
            addView(results)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.CARD)
            addView(column)
        })
        window.setLayout((resources.displayMetrics.widthPixels * 0.9).toInt().coerceAtMost(dp(640f)), (resources.displayMetrics.heightPixels * 0.85).toInt())

        if (settings.apiKey != null && query.text.isNotBlank()) search(query.text.toString(), userStarted = false)
    }

    override fun onDestroy() {
        scope.cancel()
        // Brings the band back (and reloads this title's subtitle, if one was picked).
        if (isFinishing && OverlayService.running) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD_SUBTITLE))
        }
        super.onDestroy()
    }

    private fun busy(on: Boolean) { progress.visibility = if (on) View.VISIBLE else View.GONE }

    /** The words of the last search; remembered for this title once the user searched or picked from it. */
    private var lastSearch: String? = null

    private fun search(q: String, userStarted: Boolean = true) {
        val key = settings.apiKey
        results.removeAllViews()
        if (key == null) { message.text = OpenSubtitlesApi.describeError(null, hasKey = false); return }
        if (q.isBlank()) { message.text = "작품 이름을 넣어 주세요."; return }
        lastSearch = q.trim()
        if (userStarted) store.saveQuery(title, q.trim())
        message.text = "검색 중…"
        busy(true)
        scope.launch {
            try {
                val found = OpenSubtitlesClient(key).search(q, settings.learnLang)
                message.text = if (found.isEmpty()) "결과가 없어요. 검색어를 바꾸거나(예: 영어 제목, S01E02) 파일에서 선택해 주세요." else "자막을 고르세요 (다운로드 많은 순)"
                found.take(30).forEach { results.addView(resultRow(key, it)) }
            } catch (e: OpenSubtitlesException) {
                message.text = OpenSubtitlesApi.describeError(e.httpCode, hasKey = true)
            } finally {
                busy(false)
            }
        }
    }

    private fun resultRow(key: String, r: SubtitleResult) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(12f), 0, dp(12f))
        addView(TextView(this@SubtitlePickerActivity).apply { text = r.release.ifBlank { r.fileName }; setTextColor(Glass.TEXT); textSize = 15f })
        addView(Ui.note(this@SubtitlePickerActivity, "${r.fileName} · 다운로드 ${r.downloads}회 · ${r.language}"))
        setOnClickListener { download(key, r) }
    }

    private fun download(key: String, r: SubtitleResult) {
        message.text = "받는 중…"
        busy(true)
        scope.launch {
            try {
                val bytes = OpenSubtitlesClient(key).download(r.fileId)
                lastSearch?.let { store.saveQuery(title, it) }
                finishWith(r.fileName, bytes)
            } catch (e: OpenSubtitlesException) {
                message.text = OpenSubtitlesApi.describeError(e.httpCode, hasKey = true)
            } finally {
                busy(false)
            }
        }
    }

    private fun installFromFile(uri: Uri) {
        scope.launch {
            val picked = withContext(Dispatchers.IO) { SubtitleImport.read(this@SubtitlePickerActivity, uri) }
            if (picked == null) { message.text = "파일을 열 수 없어요 (20MB 넘는 파일도 못 열어요)."; return@launch }
            finishWith(picked.name, picked.bytes)
        }
    }

    private suspend fun finishWith(fileName: String, bytes: ByteArray) {
        val result = withContext(Dispatchers.IO) {
            runCatching { SubtitleInstaller.install(store, title, settings.learnLang, fileName, bytes) }
                .getOrElse { SubtitleFile.Result.Problem("자막 파일을 처리하지 못했어요 (${SubtitleImport.describe(it)}).") }
        }
        if (result is SubtitleFile.Result.Problem) { message.text = "읽을 수 없는 자막 파일이에요: ${result.message}"; return }
        val lines = (result as SubtitleFile.Result.Ok).cues.size
        android.widget.Toast.makeText(this, "✓ 자막 ${lines}문장을 넣었어요", android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }
}
