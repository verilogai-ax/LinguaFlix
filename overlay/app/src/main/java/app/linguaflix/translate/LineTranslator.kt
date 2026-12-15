package app.linguaflix.translate

/** Remembers translated subtitle lines so each line is translated once. Failures are not remembered. */
class LineTranslator(
    private val engine: suspend (String) -> String,
    private val capacity: Int = 500,
    private val now: () -> Long = System::currentTimeMillis,
    private val retryAfterMs: Long = 15_000,
) {
    private val failedAt = HashMap<String, Long>()

    /** False for a line that failed less than [retryAfterMs] ago, so callers don't hammer the engine. */
    @Synchronized fun canTry(line: String): Boolean = failedAt[line]?.let { now() - it >= retryAfterMs } ?: true

    private val cache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > capacity
    }

    @Synchronized fun cached(line: String): String? = cache[line]

    suspend fun translate(line: String): String {
        cached(line)?.let { return it }
        // Subtitle line breaks are layout, not meaning: translate the sentence as one.
        val result = try {
            engine(line.replace('\n', ' '))
        } catch (e: Exception) {
            synchronized(this) { failedAt[line] = now() }
            throw e
        }
        synchronized(this) { cache[line] = result; failedAt.remove(line) }
        return result
    }
}
