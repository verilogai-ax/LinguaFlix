package app.linguaflix.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.linguaflix.R
import app.linguaflix.overlay.Glass.dp
import app.linguaflix.playback.Edge
import app.linguaflix.playback.RepeatMode

/**
 * Always-visible dock, a column on the right edge (clear of the player's bottom bar). To its left: the range
 * being repeated, and for a while the nudge row. In "누르고 있기" style the repeat button reports press and release instead of a tap.
 */
@SuppressLint("ViewConstructor", "SetTextI18n", "ClickableViewAccessibility")
class StudyDock(context: Context, private val actions: Actions) : LinearLayout(context) {
    private val side = LinearLayout(context).apply { orientation = VERTICAL; gravity = Gravity.END }
    interface Actions {
        fun dockRepeat()
        fun dockHoldStart()
        fun dockHoldEnd(heldMs: Long)
        fun dockAb()
        fun dockAbClear()
        fun dockTranslate()
        fun dockNudge(edge: Edge, deltaMs: Long)
        fun dockBack()
        fun dockForward()
        fun dockPrevSentence()
        fun dockNextSentence()
        fun dockSubtitles()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val hideNudge = Runnable { nudgeRow.visibility = View.GONE; syncSide() }
    private val nudgeRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        background = Glass.capsule(context, 22f)
        setPadding(context.dp(6f), context.dp(4f), context.dp(6f), context.dp(4f))
        visibility = View.GONE
    }
    private val range = TextView(context).apply {
        setTextColor(Glass.TEXT); textSize = 13f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = Glass.capsule(context, 14f)
        setPadding(context.dp(12f), context.dp(5f), context.dp(12f), context.dp(5f))
        visibility = View.GONE
    }
    private val capsule = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Glass.capsule(context, 26f)
        setPadding(context.dp(4f), context.dp(6f), context.dp(4f), context.dp(6f))
    }
    private val repeat = TextView(context).apply {
        contentDescription = "반복"
        setTextColor(Glass.TEXT); textSize = 14f; typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = context.dp(48f); minHeight = context.dp(52f)
        setPadding(context.dp(4f), context.dp(6f), context.dp(4f), context.dp(6f))
        setCompoundDrawablesRelativeWithIntrinsicBounds(0, R.drawable.ic_repeat, 0, 0)
        compoundDrawablePadding = context.dp(1f)
        setOnClickListener { actions.dockRepeat() }
    }
    private val ab = TextView(context).apply {
        text = "A–B"; contentDescription = "구간 반복 (길게 누르면 해제)"
        setTextColor(Glass.TEXT); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.06f
        gravity = Gravity.CENTER
        minWidth = context.dp(44f); minHeight = context.dp(44f)
        setPadding(context.dp(4f), 0, context.dp(4f), 0)
        setOnClickListener { actions.dockAb() }
        setOnLongClickListener { actions.dockAbClear(); true }
    }
    private val translate = icon(R.drawable.ic_translate, "한국어 번역") { actions.dockTranslate() }
    private val prevSentence = icon(R.drawable.ic_prev_sentence, "이전 문장") { actions.dockPrevSentence() }
    private val nextSentence = icon(R.drawable.ic_next_sentence, "다음 문장") { actions.dockNextSentence() }
    /** Shown instead of the sentence buttons while there is no subtitle file. */
    private val addSubtitle = icon(R.drawable.ic_folder_open, "자막 넣기") { actions.dockSubtitles() }
    private val back = seekButton(R.drawable.ic_back_5, "뒤로") { actions.dockBack() }
    private val forward = seekButton(R.drawable.ic_forward_5, "앞으로") { actions.dockForward() }

    /** Tap = all controls, drag = move the band (wired by the service). */
    val more: View = icon(R.drawable.ic_more, "버튼 더 보기 · 끌어서 위치 이동") {}

    private var holding = false
    private var pressedAt = 0L

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        side.addView(range, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        side.addView(nudgeRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6f) })
        addView(side, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(6f) })
        // One column: [이전 문장][뒤로 5][반복][앞으로 5][다음 문장] — [A–B][한][⋯]. Scrolls on a short screen.
        addView(android.widget.ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(capsule)
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        capsule.addView(addSubtitle)
        capsule.addView(prevSentence)
        capsule.addView(back)
        capsule.addView(repeat)
        capsule.addView(forward)
        capsule.addView(nextSentence)
        capsule.addView(View(context).apply { setBackgroundColor(Color.argb(46, 255, 255, 255)) },
            LayoutParams(context.dp(24f), context.dp(1f)).apply { topMargin = context.dp(4f); bottomMargin = context.dp(4f) })
        capsule.addView(ab)
        capsule.addView(translate)
        capsule.addView(more)
        for ((label, edge, delta) in listOf(
            Triple("A −0.5", Edge.A, -500L), Triple("A +0.5", Edge.A, 500L),
            Triple("B −0.5", Edge.B, -500L), Triple("B +0.5", Edge.B, 500L),
        )) {
            nudgeRow.addView(TextView(context).apply {
                text = label
                contentDescription = "${if (edge == Edge.A) "시작" else "끝"} 0.5초 ${if (delta < 0) "앞으로" else "뒤로"}"
                setTextColor(Glass.TEXT); textSize = 13f; gravity = Gravity.CENTER
                minWidth = context.dp(44f); minHeight = context.dp(40f)
                setPadding(context.dp(10f), 0, context.dp(10f), 0)
                setOnClickListener { actions.dockNudge(edge, delta); showNudge() }
            })
        }
    }

    /** "누르고 있기": press = loop start, release = loop end. Otherwise the button is a plain tap. */
    fun setHoldStyle(hold: Boolean) {
        if (!hold) { repeat.setOnTouchListener(null); return }
        repeat.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    holding = true; pressedAt = SystemClock.uptimeMillis()
                    repeat.text = "●"; repeat.setTextColor(Color.parseColor("#FF5A5F"))
                    actions.dockHoldStart()
                }
                MotionEvent.ACTION_UP -> if (holding) {
                    holding = false
                    repeat.setTextColor(Glass.TEXT); shownMode = null
                    actions.dockHoldEnd(SystemClock.uptimeMillis() - pressedAt)
                }
                // Taken away by the system (edge swipe etc.): no loop, just reset.
                MotionEvent.ACTION_CANCEL -> if (holding) {
                    holding = false
                    repeat.setTextColor(Glass.TEXT); shownMode = null
                    actions.dockHoldEnd(-1)
                }
            }
            true
        }
    }

    /** Shows the nudge row for 3s; each press extends it. */
    fun showNudge() {
        nudgeRow.visibility = View.VISIBLE; syncSide()
        handler.removeCallbacks(hideNudge)
        handler.postDelayed(hideNudge, NUDGE_MS)
    }

    /** "12:03.4 → 12:07.4 · 2/5" while repeating; null hides it. */
    fun setRange(text: String?) {
        val v = if (text == null) View.GONE else View.VISIBLE
        if (range.visibility != v) range.visibility = v
        syncSide()
        if (text != null && range.text.toString() != text) range.text = text
    }

    private var shownMode: RepeatMode? = null
    private var shownIdle: Int? = -1

    /** [idleTotal]: the repeat count setting, shown as "×5" while not repeating (null = endless). */
    fun setRepeat(mode: RepeatMode, idleTotal: Int?) {
        if (holding || (mode == shownMode && idleTotal == shownIdle)) return
        shownMode = mode; shownIdle = idleTotal
        val count = when (mode) {
            is RepeatMode.Sentence -> "${mode.played}/${mode.total ?: "∞"}"
            is RepeatMode.Replay -> "${mode.played}/${mode.total ?: "∞"}"
            else -> null
        }
        repeat.text = count ?: "×${idleTotal ?: "∞"}"
        repeat.background = if (count != null) Glass.pill(context, Glass.ACCENT) else null
        ab.text = if (mode is RepeatMode.AbPending) "A…" else "A–B"
        ab.background = when (mode) {
            is RepeatMode.Ab -> Glass.pill(context, Glass.ACCENT)
            is RepeatMode.AbPending -> Glass.pill(context, Color.argb(60, 47, 111, 237))
            else -> null
        }
        if (mode !is RepeatMode.Ab && mode !is RepeatMode.Replay) { handler.removeCallbacks(hideNudge); nudgeRow.visibility = View.GONE; syncSide() }
    }

    /** 5s and 10s have their own icons; other steps show the plain arrow with the number. */
    fun setSeekStep(ms: Long) {
        val (b, f, label) = when (ms) {
            5000L -> Triple(R.drawable.ic_back_5, R.drawable.ic_forward_5, "")
            10000L -> Triple(R.drawable.ic_back_10, R.drawable.ic_forward_10, "")
            else -> Triple(R.drawable.ic_back_any, R.drawable.ic_forward_any, (ms / 1000).toString())
        }
        back.setCompoundDrawablesRelativeWithIntrinsicBounds(0, b, 0, 0)
        forward.setCompoundDrawablesRelativeWithIntrinsicBounds(0, f, 0, 0)
        back.text = label; forward.text = label
        back.contentDescription = "${ms / 1000}초 뒤로"; forward.contentDescription = "${ms / 1000}초 앞으로"
    }

    /** Previous/next sentence need a LinguaFlix subtitle file. */
    fun setSentenceButtonsVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        if (prevSentence.visibility != v) { prevSentence.visibility = v; nextSentence.visibility = v }
        val add = if (visible) View.GONE else View.VISIBLE
        if (addSubtitle.visibility != add) addSubtitle.visibility = add
    }

    fun setTranslateVisible(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        if (translate.visibility != v) translate.visibility = v
    }

    fun setTranslate(on: Boolean, busy: Boolean) {
        translate.background = if (on) Glass.pill(context, Glass.ACCENT) else null
        translate.alpha = if (busy) 0.5f else 1f
    }

    private fun syncSide() {
        val v = if (range.visibility == View.VISIBLE || nudgeRow.visibility == View.VISIBLE) View.VISIBLE else View.GONE
        if (side.visibility != v) side.visibility = v
    }

    private fun seekButton(res: Int, description: String, onClick: () -> Unit) = TextView(context).apply {
        contentDescription = description
        setTextColor(Glass.TEXT); textSize = 13f; typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = context.dp(44f); minHeight = context.dp(44f)
        setPadding(context.dp(4f), context.dp(4f), context.dp(4f), context.dp(4f))
        setCompoundDrawablesRelativeWithIntrinsicBounds(0, res, 0, 0)
        compoundDrawablePadding = 0
        setOnClickListener { onClick() }
    }

    private fun icon(res: Int, description: String, onClick: () -> Unit) = FrameLayout(context).apply {
        contentDescription = description
        addView(ImageView(context).apply { setImageResource(res) }, FrameLayout.LayoutParams(context.dp(22f), context.dp(22f), Gravity.CENTER))
        layoutParams = LayoutParams(context.dp(44f), context.dp(44f))
        setOnClickListener { onClick() }
    }

    private companion object { const val NUDGE_MS = 3000L }
}
