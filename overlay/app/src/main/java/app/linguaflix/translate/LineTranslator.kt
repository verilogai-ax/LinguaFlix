package app.linguaflix.translate

/** Remembers translated subtitle lines so each line is translated once. Failures are not remembered. */
class LineTranslator(private val engine: suspend (String) -> String, private val capacity: Int = 500) {
    private val cache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > capacity
    }

    @Synchronized fun cached(line: String): String? = cache[line]

    suspend fun translate(line: String): String {
        cached(line)?.let { return it }
        // Subtitle line breaks are layout, not meaning: translate the sentence as one.
        val result = engine(line.replace('\n', ' '))
        synchronized(this) { cache[line] = result }
        return result
    }
}
