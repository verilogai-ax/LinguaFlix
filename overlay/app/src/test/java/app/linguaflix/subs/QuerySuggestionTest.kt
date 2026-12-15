package app.linguaflix.subs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuerySuggestionTest {
    @Test fun savedQueryWins() = assertEquals("the glory s01e03", QuerySuggestion.suggest("the glory s01e03", "x S02E01", "더 글로리"))
    @Test fun lastQueryIsBumped() = assertEquals("The Glory S01E04", QuerySuggestion.suggest(null, "The Glory S01E03", "더 글로리"))
    @Test fun bumpKeepsDigits() { assertEquals("Squid Game S01E10", QuerySuggestion.nextEpisode("Squid Game S01E09")); assertEquals("x s2e10", QuerySuggestion.nextEpisode("x s2e9")); assertNull(QuerySuggestion.nextEpisode("Squid Game")) }
    @Test fun noEpisodeFallsBackToTitle() = assertEquals("오징어 게임", QuerySuggestion.suggest(null, "Squid Game", "오징어 게임"))
    @Test fun untitledGivesBlank() { assertEquals("", QuerySuggestion.suggest(null, null, "untitled")); assertEquals("", QuerySuggestion.suggest(null, null, null)) }
    @Test fun untitledIgnoresSharedSavedQuery() = assertEquals("X S01E04", QuerySuggestion.suggest("Squid Game S01E03", "X S01E03", "untitled"))
}
