package app.linguaflix.subtitle

/** Parses SRT and WebVTT text into cues sorted by start time. */
object SubtitleParser {
    private const val STAMP = """(?:\d+:)?\d{1,2}:\d{2}(?:[.,:]\d{1,3})?"""
    /** "00:00:01,000 --> 00:00:02,000", also "00:00:01 --> …" (no ms), "00:00:01:500" (colon ms), "->". */
    private val timing = Regex("""^\s*($STAMP)\s*-{1,2}>\s*($STAMP)""")
    private val stamp = Regex("""^(?:(\d+):)?(\d{1,2}):(\d{2})(?:[.,:](\d{1,3}))?$""")
    private val number = Regex("""^\s*\d+\s*$""")
    private val htmlTag = Regex("<[^>]*>")
    /** "{\\an8}" style tags. Both braces escaped: Android's regex engine (ICU) rejects a bare "}". */
    private val assTag = Regex("""\{\\[^\}]*\}""")
    private val BOM = Char(0xFEFF)

    fun parse(fileName: String, text: String): List<Cue> {
        // Both formats are "timing line + text lines"; VTT only adds a header and cue settings.
        // Read line by line so files without blank lines between cues still work.
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').trimStart(BOM).split('\n')
        val cues = mutableListOf<Cue>()
        var i = 0
        while (i < lines.size) {
            val m = timing.find(lines[i])
            if (m == null) { i++; continue }
            val body = mutableListOf<String>()
            var j = i + 1
            while (j < lines.size) {
                val line = lines[j]
                if (line.isBlank() || timing.containsMatchIn(line)) break
                // A cue number right before the next timing line starts the next cue.
                if (number.matches(line) && j + 1 < lines.size && timing.containsMatchIn(lines[j + 1])) break
                body += line; j++
            }
            val textBody = body
                .map { decodeEntities(it.replace(htmlTag, "").replace(assTag, "")).trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            val start = toMs(m.groupValues[1])
            val end = toMs(m.groupValues[2])
            if (textBody.isNotEmpty() && start != null && end != null) cues += Cue(start, end, textBody)
            i = j
        }
        return cues.sortedBy { it.startMs }
    }

    private fun toMs(text: String): Long? {
        val m = stamp.matchEntire(text) ?: return null
        val (h, min, sec, frac) = m.destructured
        val ms = if (frac.isEmpty()) 0 else frac.padEnd(3, '0').toLong()
        return ((h.ifEmpty { "0" }.toLong() * 60 + min.toLong()) * 60 + sec.toLong()) * 1000 + ms
    }

    fun decodeEntities(s: String) = s
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace("&lrm;", "").replace("&rlm;", "").replace("&amp;", "&")
}
