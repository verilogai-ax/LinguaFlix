package app.linguaflix.overlay

data class Band(val top: Int, val height: Int, val overVideo: Boolean)

/** Where the glass band goes: in the black bar below a 16:9 video if it is tall enough, else over the video's bottom. */
object BandLayout {
    fun compute(screenW: Int, screenH: Int, minBandPx: Int, userOffsetPx: Int = 0): Band {
        val videoH = screenW * 9 / 16
        val letterboxTop = (screenH + videoH) / 2
        val letterboxH = screenH - letterboxTop
        val base = if (letterboxH >= minBandPx) Band(letterboxTop, letterboxH, false)
        else Band(screenH - minBandPx, minBandPx, true)
        val top = (base.top + userOffsetPx).coerceIn(0, maxOf(0, screenH - base.height))
        return base.copy(top = top)
    }
}
