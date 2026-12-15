package app.linguaflix.data

import android.content.Context
import java.io.File

/** File- and pref-safe key for a Netflix title; keeps Japanese and Chinese letters. */
fun titleKey(title: String): String {
    val key = title.lowercase()
        .map { if (it.isLetterOrDigit()) it else '_' }
        .joinToString("")
        .replace(Regex("_+"), "_")
        .trim('_')
        .take(80)
        .trimEnd('_')
    return key.ifEmpty { "untitled" }
}

data class TitleState(val lang: String, val subtitleFile: String?, val offsetMs: Long, val sourceName: String? = null)

/** Remembers, per title, which subtitle file was used and its sync offset. Everything stays on the phone. */
class TitleStore(context: Context) {
    private val prefs = context.getSharedPreferences("titles", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "subtitles")

    fun load(title: String): TitleState? {
        val k = titleKey(title)
        val lang = prefs.getString("$k.lang", null) ?: return null
        return TitleState(lang, prefs.getString("$k.file", null), prefs.getLong("$k.offset", 0), prefs.getString("$k.name", null))
    }

    fun saveSubtitle(title: String, lang: String, fileName: String, bytes: ByteArray) {
        val k = titleKey(title)
        val ext = if (fileName.lowercase().endsWith(".vtt")) "vtt" else "srt"
        dir.mkdirs()
        dir.listFiles { f -> f.nameWithoutExtension == k }?.forEach { it.delete() }
        val file = File(dir, "$k.$ext")
        file.writeBytes(bytes)
        prefs.edit().putString("$k.lang", lang).putString("$k.file", file.name).putString("$k.name", fileName).putLong("$k.offset", 0).apply()
    }

    fun saveOffset(title: String, offsetMs: Long) {
        prefs.edit().putLong("${titleKey(title)}.offset", offsetMs).apply()
    }

    /** Search words the user typed for this title; also kept as the latest search. */
    fun saveQuery(title: String, query: String) {
        val edit = prefs.edit().putString(LAST_QUERY, query)
        if (titleKey(title) != "untitled") edit.putString("${titleKey(title)}.query", query)
        edit.apply()
    }

    fun loadQuery(title: String): String? = prefs.getString("${titleKey(title)}.query", null)

    fun lastQuery(): String? = prefs.getString(LAST_QUERY, null)

    fun readSubtitle(state: TitleState): ByteArray? =
        state.subtitleFile?.let { File(dir, it) }?.takeIf { it.isFile }?.readBytes()

    private companion object { const val LAST_QUERY = "_last_query" }
}
