package app.linguaflix.data

import app.linguaflix.subtitle.Cue
import app.linguaflix.subtitle.SubtitleFile

object SubtitleInstaller {
    fun parse(fileName: String, bytes: ByteArray, lang: String): List<Cue> =
        (SubtitleFile.read(fileName, bytes, lang) as? SubtitleFile.Result.Ok)?.cues ?: emptyList()

    /** Saves the file for [title] only if it holds at least one readable line; else returns why not. */
    fun install(store: TitleStore, title: String, lang: String, fileName: String, bytes: ByteArray): String? =
        when (val r = SubtitleFile.read(fileName, bytes, lang)) {
            is SubtitleFile.Result.Problem -> r.message
            is SubtitleFile.Result.Ok -> { store.saveSubtitle(title, lang, fileName, bytes); null }
        }
}
