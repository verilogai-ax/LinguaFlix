package app.linguaflix.subtitle

/** SAMI (.smi), common for Korean subtitles: "<SYNC Start=ms><P Class=ENCC>text", often several languages. */
object SamiParser {
    private val sync = Regex("""<sync\b[^>]*?start\s*=\s*["']?(\d+)[^>]*>""", RegexOption.IGNORE_CASE)
    private val para = Regex("""<p\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val classAttr = Regex("""class\s*=\s*["']?([\w-]+)""", RegexOption.IGNORE_CASE)
    private val br = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val tag = Regex("<[^>]*>")
    private val end = Regex("""</body>|</sami>""", RegexOption.IGNORE_CASE)

    fun parse(text: String, lang: String): List<Cue> {
        val body = text.substring(0, end.find(text)?.range?.first ?: text.length)
        val syncs = sync.findAll(body).toList()
        // (class, start, text) for every paragraph; a SYNC without <P> counts as class "".
        val entries = mutableListOf<Triple<String, Long, String>>()
        for ((k, s) in syncs.withIndex()) {
            val start = s.groupValues[1].toLongOrNull() ?: continue
            val chunk = body.substring(s.range.last + 1, if (k + 1 < syncs.size) syncs[k + 1].range.first else body.length)
            val ps = para.findAll(chunk).toList()
            if (ps.isEmpty()) { entries += Triple("", start, clean(chunk)); continue }
            for ((pi, p) in ps.withIndex()) {
                val cls = classAttr.find(p.groupValues[1])?.groupValues?.get(1)?.uppercase() ?: ""
                val t = chunk.substring(p.range.last + 1, if (pi + 1 < ps.size) ps[pi + 1].range.first else chunk.length)
                entries += Triple(cls, start, clean(t))
            }
        }
        val classes = entries.map { it.first }.distinct()
        val chosen = pickClass(classes, lang) ?: return emptyList()
        val mine = entries.filter { it.first == chosen }.sortedBy { it.second }
        val cues = mutableListOf<Cue>()
        for ((i, e) in mine.withIndex()) {
            if (e.third.isEmpty()) continue
            val next = mine.drop(i + 1).firstOrNull { it.second > e.second }?.second ?: (e.second + 3000)
            cues += Cue(e.second, next, e.third)
        }
        return cues
    }

    private fun clean(html: String): String = SubtitleParser.decodeEntities(html.replace(br, "\n").replace(tag, ""))
        .replace(' ', ' ')
        .split('\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    /** The learning language's class (ENCC, JPCC, CNCC…), else anything that isn't Korean, else the first. */
    private fun pickClass(classes: List<String>, lang: String): String? {
        val keys = when (lang) { "ja" -> listOf("JP", "JA"); "zh" -> listOf("CN", "ZH", "CH", "TW"); else -> listOf("EN", "EG", "US") }
        return classes.firstOrNull { c -> keys.any { c.startsWith(it) } }
            ?: classes.firstOrNull { !it.startsWith("KR") && !it.startsWith("KO") }
            ?: classes.firstOrNull()
    }
}
