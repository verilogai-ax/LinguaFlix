package app.linguaflix.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import app.linguaflix.overlay.Glass
import app.linguaflix.overlay.Glass.dp

/** Small helpers so the app screens share the glass band's dark look. */
internal object Ui {
    val BG = Color.parseColor("#0B0E13")
    val CARD = Color.parseColor("#151A22")

    fun card(context: Context) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(CARD); cornerRadius = context.dp(18f).toFloat()
            setStroke(context.dp(1f), Color.argb(30, 255, 255, 255))
        }
        setPadding(context.dp(18f), context.dp(16f), context.dp(18f), context.dp(16f))
    }

    fun title(context: Context, text: String, size: Float = 16f) = TextView(context).apply {
        this.text = text; setTextColor(Glass.TEXT); textSize = size; typeface = Typeface.DEFAULT_BOLD
    }

    fun note(context: Context, text: String) = TextView(context).apply {
        this.text = text; setTextColor(Glass.MUTED); textSize = 13f
        setPadding(0, context.dp(4f), 0, 0)
    }

    fun button(context: Context, text: String, primary: Boolean = false, onClick: () -> Unit) = TextView(context).apply {
        this.text = text
        setTextColor(Glass.TEXT)
        textSize = 15f
        typeface = if (primary) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        gravity = Gravity.CENTER
        minHeight = context.dp(48f)
        setPadding(context.dp(18f), 0, context.dp(18f), 0)
        background = Glass.pill(context, if (primary) Glass.ACCENT else Color.argb(26, 255, 255, 255))
        setOnClickListener { onClick() }
    }

    /** One-of-many chips; [onPick] gets the index. */
    fun choices(context: Context, labels: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, context.dp(10f), 0, 0) }
        val chips = labels.map { label -> Glass.chip(context, label) {} }
        fun paint(sel: Int) = chips.forEachIndexed { i, c ->
            c.background = Glass.pill(context, if (i == sel) Glass.ACCENT else Color.argb(26, 255, 255, 255))
        }
        chips.forEachIndexed { i, c ->
            c.setOnClickListener { paint(i); onPick(i) }
            row.addView(c, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(8f) })
        }
        paint(selected)
        return row
    }
}
