package app.linguaflix.notes

import android.content.Context
import java.io.File

/** The repeated sentences, kept only on this phone (files/study_notes.tsv). */
class StudyNoteFile(context: Context) {
    private val file = File(context.filesDir, "study_notes.tsv")

    fun load(): List<StudyNote> = synchronized(LOCK) {
        runCatching { if (file.exists()) StudyNotes.decode(file.readText()) else emptyList() }.getOrDefault(emptyList())
    }

    /** Adds the repeats and returns the sentence's total so far. */
    fun add(note: StudyNote): Int = synchronized(LOCK) {
        val list = StudyNotes.add(load(), note)
        write(list)
        list.last().repeats
    }

    fun clear() = synchronized(LOCK) { file.delete(); Unit }

    private fun write(list: List<StudyNote>) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(StudyNotes.encode(list))
        tmp.renameTo(file)
    }

    private companion object { val LOCK = Any() }
}
