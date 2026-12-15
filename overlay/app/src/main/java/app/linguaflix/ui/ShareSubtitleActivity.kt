package app.linguaflix.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import app.linguaflix.data.SubtitleInstaller
import app.linguaflix.subtitle.SubtitleFile
import app.linguaflix.data.TitleStore
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.overlay.OverlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "공유 → LinguaFlix" or "LinguaFlix로 열기" on a subtitle file: puts it on the title being studied. */
class ShareSubtitleActivity : AppCompatActivity() {
    private val scope = MainScope()
    private lateinit var message: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        val title = settings.lastTitle
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> intent.data
        }
        val sharedText = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null

        message = Ui.note(this, "")
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.CARD)
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
            addView(Ui.title(this@ShareSubtitleActivity, "LinguaFlix 자막 넣기", 18f))
            addView(message)
            addView(buttons)
        })

        fun closeButton() = Ui.button(this, "닫기") { finish() }
        when {
            uri == null && SubtitleImport.fromSharedText(sharedText) == null -> {
                message.text = "자막 파일이 오지 않았어요. 내 파일 앱에서 .srt 파일을 골라 공유해 주세요."
                buttons.addView(closeButton())
            }
            title == null -> {
                message.text = "어느 작품의 자막인지 아직 몰라요.\n넷플릭스에서 작품을 틀고 LinguaFlix 학습 창을 한 번 켠 뒤 다시 공유해 주세요."
                buttons.addView(closeButton())
            }
            else -> {
                message.text = "지금 보는 작품에 넣을까요?\n“$title”"
                buttons.addView(Ui.button(this, "넣기", primary = true) { install(settings, title, uri, sharedText) })
                buttons.addView(android.view.View(this), LinearLayout.LayoutParams(dp(8f), 1))
                buttons.addView(closeButton())
            }
        }
    }

    private fun install(settings: Settings, title: String, uri: Uri?, sharedText: String?) {
        message.text = "넣는 중…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val picked = uri?.let { SubtitleImport.read(this@ShareSubtitleActivity, it) } ?: SubtitleImport.fromSharedText(sharedText)
                    ?: return@withContext SubtitleFile.Result.Problem("파일을 열 수 없어요 (20MB 넘는 파일도 못 열어요).")
                runCatching { SubtitleInstaller.install(TitleStore(this@ShareSubtitleActivity), title, settings.learnLang, picked.name, picked.bytes) }
                    .getOrElse { SubtitleFile.Result.Problem("자막 파일을 처리하지 못했어요 (${SubtitleImport.describe(it)}).") }
            }
            if (result is SubtitleFile.Result.Problem) { message.text = "읽을 수 없는 자막 파일이에요: ${result.message}"; return@launch }
            val lines = (result as SubtitleFile.Result.Ok).cues.size
            if (OverlayService.running) {
                startService(Intent(this@ShareSubtitleActivity, OverlayService::class.java).setAction(OverlayService.ACTION_RELOAD_SUBTITLE))
            }
            Toast.makeText(this@ShareSubtitleActivity, "✓ 자막 ${lines}문장을 넣었어요 · 영상 앱으로 돌아가세요", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
