package app.linguaflix.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import app.linguaflix.overlay.Glass.dp

/** Small glass panel: nudge the subtitle sync, align to the sentence heard now, change subtitle file. */
@SuppressLint("ViewConstructor", "SetTextI18n")
class SyncPanel(
    context: Context,
    onNudge: (Long) -> Unit,
    onAlignNow: () -> Unit,
    onChangeSubtitle: () -> Unit,
    onClose: () -> Unit,
    onTextSize: (Int) -> Unit,
) : LinearLayout(context) {
    private val size = TextView(context).apply {
        setTextColor(Glass.TEXT); textSize = 15f; gravity = Gravity.CENTER
        minWidth = context.dp(64f)
    }
    private val value = TextView(context).apply {
        setTextColor(Glass.TEXT); textSize = 15f; gravity = Gravity.CENTER
        minWidth = context.dp(84f)
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = Glass.capsule(context, 18f)
        setPadding(context.dp(14f), context.dp(12f), context.dp(14f), context.dp(12f))
        addView(TextView(context).apply {
            text = "자막 싱크"; setTextColor(Glass.MUTED); textSize = 12f
        })
        addView(row(
            Glass.chip(context, "−1초") { onNudge(-1000) },
            Glass.chip(context, "−0.1초") { onNudge(-100) },
            value,
            Glass.chip(context, "+0.1초") { onNudge(100) },
            Glass.chip(context, "+1초") { onNudge(1000) },
        ))
        addView(TextView(context).apply {
            text = "자막 글자 크기"; setTextColor(Glass.MUTED); textSize = 12f
            setPadding(0, context.dp(10f), 0, 0)
        })
        addView(row(
            Glass.chip(context, "가 작게") { onTextSize(-1) },
            size,
            Glass.chip(context, "가 크게") { onTextSize(1) },
        ))
        addView(row(
            Glass.chip(context, "지금 들리는 문장에 맞추기") { onAlignNow() },
            Glass.chip(context, "자막 바꾸기") { onChangeSubtitle() },
            Glass.chip(context, "닫기") { onClose() },
        ))
    }

    fun setOffset(ms: Long) {
        value.text = (if (ms >= 0) "+" else "−") + "%.1f초".format(kotlin.math.abs(ms) / 1000.0)
    }

    fun setTextSize(sp: Int) { size.text = "${sp}" }

    private fun row(vararg views: TextView) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(0, context.dp(8f), 0, 0)
        views.forEach { addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(6f) }) }
    }
}
