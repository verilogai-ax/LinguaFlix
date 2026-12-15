package app.linguaflix.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import app.linguaflix.data.SubtitleInstaller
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

/** Dialog over Netflix: search OpenSubtitles for this title, or pick a .srt/.vtt file. */
class SubtitlePickerActivity : AppCompatActivity() {
    private val scope = MainScope()
    private lateinit var settings: Settings
    private lateinit var store: TitleStore
    private lateinit var title: String
    private lateinit var message: TextView
    private lateinit var progress: ProgressBar
    private lateinit var results: LinearLayout

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::installFromFile) }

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
            addView(Ui.title(this@SubtitlePickerActivity, "$lang 자막 고르기", 18f))
            addView(Ui.note(this@SubtitlePickerActivity, "영어 제목 + S01E01로 검색하면 잘 찾아져요 (예: The Glory S01E03)"))
            addView(query)
            addView(LinearLayout(this@SubtitlePickerActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(Ui.button(this@SubtitlePickerActivity, "검색", primary = true) { search(query.text.toString()) })
                addView(View(this@SubtitlePickerActivity), LinearLayout.LayoutParams(dp(8f), 1))
                addView(Ui.button(this@SubtitlePickerActivity, "파일에서 선택") { pickFile.launch(arrayOf("*/*")) })
                addView(View(this@SubtitlePickerActivity), LinearLayout.LayoutParams(dp(8f), 1))
                addView(Ui.button(this@SubtitlePickerActivity, "닫기") { finish() })
            })
            addView(progress)
            addView(message)
            addView(results)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.CARD)
            addView(column)
        })
        window.setLayout((resources.displayMetrics.widthPixels * 0.9).toInt().coerceAtMost(dp(640f)), (resources.displayMetrics.heightPixels * 0.85).toInt())

        if (query.text.isNotBlank()) search(query.text.toString(), userStarted = false)
        else if (settings.apiKey == null) message.text = OpenSubtitlesApi.describeError(null, hasKey = false)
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
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: ""
        if (!name.lowercase().let { it.endsWith(".srt") || it.endsWith(".vtt") }) {
            message.text = "SRT 또는 VTT 자막 파일만 쓸 수 있어요."
            return
        }
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }
            if (bytes == null) { message.text = "파일을 열 수 없어요."; return@launch }
            finishWith(name, bytes)
        }
    }

    private suspend fun finishWith(fileName: String, bytes: ByteArray) {
        val ok = withContext(Dispatchers.IO) { runCatching { SubtitleInstaller.install(store, title, settings.learnLang, fileName, bytes) }.getOrDefault(false) }
        if (!ok) { message.text = "읽을 수 없는 자막 파일이에요. 다른 자막을 골라 주세요."; return }
        finish()
    }
}
