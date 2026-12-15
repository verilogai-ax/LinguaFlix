package app.linguaflix.subtitle

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Android's regex engine (ICU) rejects a "}" that does not close a {n,m} quantifier, which desktop Java
 * accepts — so such a pattern passes here and crashes on the phone. Escape it as "\}".
 */
class AndroidRegexTest {
    private val literal = Regex("(?:Regex|toRegex|Pattern\\.compile)\\(\\s*(\"\"\"[\\s\\S]*?\"\"\"|\"(?:[^\"\\\\]|\\\\.)*\")")
    private val quantifier = Regex("\\{\\d+(?:,\\d*)?\\}")

    @Test fun noBareClosingBraceInPatterns() {
        val bad = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { f ->
            literal.findAll(f.readText()).map { f.name to it.groupValues[1] }
        }.filter { (_, p) ->
            val stripped = quantifier.replace(p.replace("\\\\", ""), "")
            Regex("(?<!\\\\)\\}").containsMatchIn(stripped)
        }.toList()
        assertTrue("Escape '}' in: $bad", bad.isEmpty())
    }
}
