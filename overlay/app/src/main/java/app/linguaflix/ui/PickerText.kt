package app.linguaflix.ui

import app.linguaflix.overlay.OverlayService

/** Short texts for the subtitle window. */
object PickerText {
    fun titleLine(title: String): String =
        if (title == OverlayService.UNTITLED) "작품: (제목을 아직 몰라요 — 영상을 재생하면 알아요)" else "작품: $title"

    /** Stored names can be long release names; keep the start and the extension. */
    fun shortName(name: String, max: Int = 40): String {
        if (name.length <= max) return name
        val ext = name.substringAfterLast('.', "").takeIf { it.length in 1..5 }?.let { ".$it" } ?: ""
        return name.take(max - ext.length - 1) + "…" + ext
    }
}
