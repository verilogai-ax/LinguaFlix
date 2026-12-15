package app.linguaflix.subs

/** What to pre-fill in the subtitle search box. */
object QuerySuggestion {
    private val episode = Regex("""([Ss])(\d+)([Ee])(\d+)""")

    fun suggest(savedForTitle: String?, lastQuery: String?, netflixTitle: String?): String =
        // Without a real title every show shares the "untitled" slot, so its saved query means nothing.
        savedForTitle?.takeIf { it.isNotBlank() && !netflixTitle.isNullOrBlank() && netflixTitle != "untitled" }
            ?: lastQuery?.let(::nextEpisode)
            ?: netflixTitle?.takeIf { it.isNotBlank() && it != "untitled" }
            ?: ""

    /** "Show S01E09" → "Show S01E10" (keeps letter case and zero padding); null without an episode tag. */
    fun nextEpisode(query: String): String? {
        val m = episode.find(query) ?: return null
        val (s, season, e, ep) = m.destructured
        val next = (ep.toInt() + 1).toString().padStart(ep.length, '0')
        return query.replaceRange(m.range, "$s$season$e$next")
    }
}
