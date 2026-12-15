package app.linguaflix.data

import app.linguaflix.subtitle.Cue
import app.linguaflix.subtitle.SubtitleFile

object SubtitleInstaller {
    fun parse(fileName: String, bytes: ByteArray, lang: String): List<Cue> =
        (SubtitleFile.read(fileName, bytes, lang) as? SubtitleFile.Result.Ok)?.cues ?: emptyList()

    /** Saves the file for [title] only if it holds at least one readable line. Ok tells how many lines. */
    fun install(store: TitleStore, title: String, lang: String, fileName: String, bytes: ByteArray): SubtitleFile.Result {
        val r = SubtitleFile.read(fileName, bytes, lang)
        if (r is SubtitleFile.Result.Ok) store.saveSubtitle(title, lang, fileName, bytes)
        return r
    }
}
