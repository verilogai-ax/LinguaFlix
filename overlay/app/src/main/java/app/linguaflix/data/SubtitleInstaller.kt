package app.linguaflix.data

import app.linguaflix.subtitle.Cue
import app.linguaflix.subtitle.SubtitleDecoder
import app.linguaflix.subtitle.SubtitleParser

object SubtitleInstaller {
    fun parse(fileName: String, bytes: ByteArray, lang: String): List<Cue> =
        SubtitleParser.parse(fileName, SubtitleDecoder.decode(bytes, lang))

    /** Saves the file for [title] only if it holds at least one readable line. */
    fun install(store: TitleStore, title: String, lang: String, fileName: String, bytes: ByteArray): Boolean {
        if (parse(fileName, bytes, lang).isEmpty()) return false
        store.saveSubtitle(title, lang, fileName, bytes)
        return true
    }
}
