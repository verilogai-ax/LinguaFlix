package app.linguaflix.notes

/** A sentence the user repeated, kept for the Word export. [korean] is the on-phone translation if one was ready. */
data class StudyNote(
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val korean: String?,
    val repeats: Int,
    val savedAt: Long,
)

/** The saved list: one line per sentence, tab-separated, with \\ \t \n escaped. */
object StudyNotes {
    const val MAX = 2000
    /** Only sentences repeated this many times in total (since the app was first used) go into the Word file. */
    const val EXPORT_MIN_REPEATS = 5

    fun forExport(list: List<StudyNote>): List<StudyNote> = list.filter { it.repeats >= EXPORT_MIN_REPEATS }

    /** Same work and same start = same sentence: add up repeats, keep a newer translation, move it to the end. */
    fun add(list: List<StudyNote>, note: StudyNote): List<StudyNote> {
        val old = list.firstOrNull { it.title == note.title && it.startMs == note.startMs }
        val merged = if (old == null) note else note.copy(repeats = old.repeats + note.repeats, korean = note.korean ?: old.korean)
        return (list.filter { it !== old } + merged).takeLast(MAX)
    }

    fun encode(list: List<StudyNote>): String = list.joinToString("\n") { n ->
        listOf(esc(n.title), n.startMs.toString(), n.endMs.toString(), esc(n.text), n.korean?.let(::esc) ?: NULL,
            n.repeats.toString(), n.savedAt.toString()).joinToString("\t")
    }

    fun decode(text: String): List<StudyNote> = text.lines().mapNotNull { line ->
        val f = line.split('\t')
        if (f.size != 7) return@mapNotNull null
        runCatching {
            StudyNote(unesc(f[0]), f[1].toLong(), f[2].toLong(), unesc(f[3]), if (f[4] == NULL) null else unesc(f[4]), f[5].toInt(), f[6].toLong())
        }.getOrNull()
    }

    private const val NULL = "\\N"

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "")

    private fun unesc(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                out.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] })
                i += 2
            } else { out.append(c); i++ }
        }
        return out.toString()
    }
}
