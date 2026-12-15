package app.linguaflix.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView

/** Shared look of the glass band (design "최종 — 글래스 밴드 + 단어 사전 카드"). */
internal object Glass {
    val TEXT = Color.parseColor("#F2F4F7")
    val MUTED = Color.parseColor("#A8B0BD")
    val ACCENT = Color.parseColor("#2F6FED")
    val CONNECTED = Color.parseColor("#4ADE80")

    fun Context.dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    /** Capsule: dark glass (no real blur — overlay windows can only blur the whole screen behind them). */
    fun capsule(context: Context, radiusDp: Float = 30f) = GradientDrawable().apply {
        setColor(Color.parseColor("#B3101418"))
        cornerRadius = context.dp(radiusDp).toFloat()
        setStroke(context.dp(1f), Color.argb(36, 255, 255, 255))
    }

    fun pill(context: Context, color: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = context.dp(22f).toFloat()
    }

    fun chip(context: Context, label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        setTextColor(TEXT)
        textSize = 13f
        gravity = Gravity.CENTER
        minHeight = context.dp(40f)
        setPadding(context.dp(14f), 0, context.dp(14f), 0)
        background = pill(context, Color.argb(26, 255, 255, 255))
        setOnClickListener { onClick() }
    }

    fun shadow(view: TextView) = view.setShadowLayer(8f, 0f, 2f, Color.argb(200, 0, 0, 0))
}
