package app.linguaflix.subtitle

/** Parses SRT and WebVTT text into cues sorted by start time. */
object SubtitleParser {
    private val timing = Regex(
        """^\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})\s*-->\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3})""",
    )
    private val htmlTag = Regex("<[^>]*>")
    private val assTag = Regex("""\{\\[^}]*}""")
    private val BOM = Char(0xFEFF)

    fun parse(fileName: String, text: String): List<Cue> {
        // Both formats are "timing line + text lines" blocks; VTT only adds a header and cue settings.
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n').trimStart(BOM)
        val cues = mutableListOf<Cue>()
        for (block in normalized.split(Regex("\n\\s*\n"))) {
            val lines = block.split('\n')
            val i = lines.indexOfFirst { timing.containsMatchIn(it) }
            if (i < 0) continue
            val m = timing.find(lines[i]) ?: continue
            val body = lines.drop(i + 1)
                .map { decodeEntities(it.replace(htmlTag, "").replace(assTag, "")).trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (body.isEmpty()) continue
            cues += Cue(toMs(m.groupValues[1]), toMs(m.groupValues[2]), body)
        }
        return cues.sortedBy { it.startMs }
    }

    private fun toMs(stamp: String): Long {
        val parts = stamp.replace(',', '.').split(':')
        val seconds = parts.last().toDouble()
        val minutes = parts.getOrNull(parts.size - 2)?.toLong() ?: 0
        val hours = if (parts.size == 3) parts[0].toLong() else 0
        return Math.round((hours * 3600 + minutes * 60 + seconds) * 1000)
    }

    private fun decodeEntities(s: String) = s
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace("&lrm;", "").replace("&rlm;", "").replace("&amp;", "&")
}
