package app.linguaflix.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.linguaflix.R
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.playback.Edge
import app.linguaflix.playback.RepeatMode

/** Always-visible small dock: [반복] [A–B] [한] [⋯], with a nudge row that appears above it for a while. */
@SuppressLint("ViewConstructor", "SetTextI18n")
class StudyDock(context: Context, private val actions: Actions) : LinearLayout(context) {
    interface Actions {
        fun dockRepeat()
        fun dockAb()
        fun dockAbClear()
        fun dockTranslate()
        fun dockNudge(edge: Edge, deltaMs: Long)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val hideNudge = Runnable { nudgeRow.visibility = View.GONE }
    private val nudgeRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        background = Glass.capsule(context, 22f)
        setPadding(context.dp(6f), context.dp(4f), context.dp(6f), context.dp(4f))
        visibility = View.GONE
    }
    private val capsule = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = Glass.capsule(context, 26f)
        setPadding(context.dp(6f), context.dp(4f), context.dp(6f), context.dp(4f))
    }
    private val repeat = button("", "반복") { actions.dockRepeat() }.apply {
        setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_repeat, 0, 0, 0)
        compoundDrawablePadding = context.dp(4f)
    }
    private val ab = button("A–B", "구간 반복 (길게 누르면 해제)") { actions.dockAb() }.apply {
        setOnLongClickListener { actions.dockAbClear(); true }
    }
    private val translate = button("한", "한국어 번역") { actions.dockTranslate() }

    /** Tap = all controls, drag = move the band (wired by the service). */
    val more: View = TextView(context).apply {
        text = "⋯"; setTextColor(Glass.TEXT); textSize = 20f; gravity = Gravity.CENTER
        contentDescription = "버튼 더 보기 · 끌어서 위치 이동"
        minWidth = context.dp(44f); minHeight = context.dp(44f)
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.END
        addView(nudgeRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dp(8f) })
        addView(capsule, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        capsule.addView(repeat)
        capsule.addView(ab)
        capsule.addView(translate)
        capsule.addView(more)
        for ((label, edge, delta) in listOf(
            Triple("A −0.5", Edge.A, -500L), Triple("A +0.5", Edge.A, 500L),
            Triple("B −0.5", Edge.B, -500L), Triple("B +0.5", Edge.B, 500L),
        )) {
            nudgeRow.addView(button(label, "${if (edge == Edge.A) "시작" else "끝"} ${if (delta < 0) "0.5초 앞으로" else "0.5초 뒤로"}") {
                actions.dockNudge(edge, delta); showNudge()
            }.apply { textSize = 13f; typeface = Typeface.DEFAULT })
        }
    }

    /** Shows the nudge row for 3s; each press extends it. */
    fun showNudge() {
        nudgeRow.visibility = View.VISIBLE
        handler.removeCallbacks(hideNudge)
        handler.postDelayed(hideNudge, NUDGE_MS)
    }

    private var shownMode: RepeatMode? = null

    fun setRepeat(mode: RepeatMode) {
        if (mode == shownMode) return
        shownMode = mode
        val count = when (mode) {
            is RepeatMode.Sentence -> "${mode.played}/${mode.total ?: "∞"}"
            is RepeatMode.Replay -> "${mode.played}/${mode.total ?: "∞"}"
            else -> null
        }
        repeat.text = count ?: ""
        repeat.background = if (count != null) Glass.pill(context, Glass.ACCENT) else null
        ab.text = if (mode is RepeatMode.AbPending) "A…" else "A–B"
        ab.background = when (mode) {
            is RepeatMode.Ab -> Glass.pill(context, Glass.ACCENT)
            is RepeatMode.AbPending -> Glass.pill(context, Color.argb(60, 47, 111, 237))
            else -> null
        }
        if (mode !is RepeatMode.Ab && mode !is RepeatMode.Replay) { handler.removeCallbacks(hideNudge); nudgeRow.visibility = View.GONE }
    }

    fun setTranslateVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        if (translate.visibility != v) translate.visibility = v
    }

    fun setTranslate(on: Boolean, busy: Boolean) {
        translate.text = if (busy) "한…" else "한"
        translate.background = if (on) Glass.pill(context, Glass.ACCENT) else null
    }

    private fun button(label: String, description: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        contentDescription = description
        setTextColor(Glass.TEXT)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = context.dp(44f)
        minHeight = context.dp(44f)
        setPadding(context.dp(12f), 0, context.dp(12f), 0)
        setOnClickListener { onClick() }
    }

    private companion object { const val NUDGE_MS = 3000L }
}
