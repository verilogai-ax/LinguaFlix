package app.linguaflix.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.linguaflix.R
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.playback.RepeatMode

/** Band content: optional sync panel, the subtitle line, and the control capsule (shown on tap). */
@SuppressLint("ViewConstructor", "SetTextI18n")
class GlassBandView(context: Context, private val actions: Actions) : LinearLayout(context) {
    interface Actions {
        fun previousSentence()
        fun back()
        fun toggleRepeat()
        fun tapAb()
        fun forward()
        fun nextSentence()
        fun openSync()
        fun openSubtitles()
        fun toggleSubtitle()
        fun closeOverlay()
        fun exportNotes()
    }

    private lateinit var subtitleToggle: View

    val subtitle = TextView(context).apply {
        setTextColor(Glass.TEXT)
        textSize = 22f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        letterSpacing = 0.01f
        setLineSpacing(0f, 1.1f)
        Glass.shadow(this)
    }
    val controls = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Glass.capsule(context)
        setPadding(context.dp(10f), context.dp(6f), context.dp(10f), context.dp(6f))
        visibility = View.GONE
    }
    private val backLabel: TextView
    private val forwardLabel: TextView
    private val repeatButton: TextView
    private val abButton: TextView
    var syncPanel: View? = null
        set(value) {
            field?.let { removeView(it) }
            field = value
            value?.let { addView(it, 0, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dp(10f) }) }
        }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
        setPadding(context.dp(24f), context.dp(8f), context.dp(24f), context.dp(14f))
        addView(subtitle, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(controls, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(56f)).apply { topMargin = context.dp(14f) })

        controls.addView(iconButton(R.drawable.ic_prev_sentence, "이전 문장") { actions.previousSentence() })
        backLabel = labeledButton(R.drawable.ic_back_5, "", "뒤로") { actions.back() }
        controls.addView(backLabel)
        repeatButton = labeledButton(R.drawable.ic_repeat, "", "한 문장 반복") { actions.toggleRepeat() }
        controls.addView(repeatButton)
        abButton = textButton("A–B", "구간 반복") { actions.tapAb() }
        controls.addView(abButton)
        forwardLabel = labeledButton(R.drawable.ic_forward_5, "", "앞으로") { actions.forward() }
        controls.addView(forwardLabel)
        controls.addView(iconButton(R.drawable.ic_next_sentence, "다음 문장") { actions.nextSentence() })
        controls.addView(View(context).apply { setBackgroundColor(Color.argb(46, 255, 255, 255)) },
            LayoutParams(context.dp(1f), context.dp(24f)).apply { marginStart = context.dp(4f); marginEnd = context.dp(4f) })
        subtitleToggle = iconButton(R.drawable.ic_subtitles, "자막 보이기/숨기기") { actions.toggleSubtitle() }
        controls.addView(subtitleToggle)
        controls.addView(iconButton(R.drawable.ic_folder_open, "자막 넣기") { actions.openSubtitles() })
        controls.addView(iconButton(R.drawable.ic_tune, "싱크·글자 크기") { actions.openSync() })
        controls.addView(iconButton(R.drawable.ic_export_doc, "Word 내보내기 (5번 반복한 문장)") { actions.exportNotes() })
        controls.addView(iconButton(R.drawable.ic_close, "학습 창 끄기") { actions.closeOverlay() })
    }

    /** Dimmed with a slash-like fade when LinguaFlix's subtitle is hidden. */
    fun setSubtitleShown(shown: Boolean) {
        subtitleToggle.alpha = if (shown) 1f else 0.35f
        subtitleToggle.contentDescription = if (shown) "자막 숨기기" else "자막 보이기"
    }

    /** 5s and 10s have their own icons; other steps show the plain arrow with the number. */
    fun setSeekStep(ms: Long) {
        val (back, fwd, label) = when (ms) {
            5000L -> Triple(R.drawable.ic_back_5, R.drawable.ic_forward_5, "")
            10000L -> Triple(R.drawable.ic_back_10, R.drawable.ic_forward_10, "")
            else -> Triple(R.drawable.ic_back_any, R.drawable.ic_forward_any, (ms / 1000).toString())
        }
        backLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(back, 0, 0, 0)
        forwardLabel.setCompoundDrawablesRelativeWithIntrinsicBounds(fwd, 0, 0, 0)
        backLabel.text = label; forwardLabel.text = label
    }

    private var shownMode: RepeatMode? = null
    private var shownIdle: Int? = -1

    /** [idleTotal]: the repeat count setting, shown as "×5" while not repeating (null = endless). */
    fun setRepeat(mode: RepeatMode, idleTotal: Int?) {
        if (mode == shownMode && idleTotal == shownIdle) return
        shownMode = mode; shownIdle = idleTotal
        val count = when (mode) {
            is RepeatMode.Sentence -> "${mode.played}/${mode.total ?: "∞"}"
            is RepeatMode.Replay -> "${mode.played}/${mode.total ?: "∞"}"
            else -> null
        }
        repeatButton.text = count ?: "×${idleTotal ?: "∞"}"
        repeatButton.background = if (count != null) Glass.pill(context, Glass.ACCENT) else null
        abButton.text = if (mode is RepeatMode.AbPending) "A…" else "A–B"
        abButton.background = when (mode) {
            is RepeatMode.Ab -> Glass.pill(context, Glass.ACCENT)
            is RepeatMode.AbPending -> Glass.pill(context, Color.argb(60, 47, 111, 237))
            else -> null
        }
    }

    private fun base(view: TextView, description: String, onClick: () -> Unit) = view.apply {
        contentDescription = description
        setTextColor(Glass.TEXT)
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = context.dp(44f)
        minHeight = context.dp(44f)
        setOnClickListener { onClick() }
    }

    private fun iconButton(icon: Int, description: String, onClick: () -> Unit) = FrameLayout(context).apply {
        contentDescription = description
        addView(ImageView(context).apply { setImageResource(icon) },
            FrameLayout.LayoutParams(context.dp(24f), context.dp(24f), Gravity.CENTER))
        layoutParams = LayoutParams(context.dp(44f), context.dp(44f))
        setOnClickListener { onClick() }
    }

    private fun labeledButton(icon: Int, label: String, description: String, onClick: () -> Unit) =
        base(TextView(context), description, onClick).apply {
            text = label
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            compoundDrawablePadding = context.dp(4f)
            setPadding(context.dp(12f), 0, context.dp(12f), 0)
        }

    private fun textButton(label: String, description: String, onClick: () -> Unit) =
        base(TextView(context), description, onClick).apply {
            text = label
            letterSpacing = 0.06f
            setPadding(context.dp(12f), 0, context.dp(12f), 0)
        }
}
