package app.linguaflix.probe

import app.linguaflix.playback.PlaybackMath

/** SPIKE: in-memory record of what the probe saw, turned into a copyable report. */
object ProbeLog {
    @Volatile var connected = false
    var events = 0
    val eventTypes = linkedMapOf<String, Int>()
    val silentViews = linkedMapOf<String, Int>()
    val bounds = linkedMapOf<String, String>()
    private val last = mutableMapOf<String, String>()
    private val distinct = linkedMapOf<String, MutableSet<String>>()
    private data class Change(val atMs: Long, val posMs: Long, val key: String, val text: String)
    private val changes = ArrayDeque<Change>()

    @Synchronized fun record(seen: Map<String, String>, posMs: Long, nowMs: Long) {
        val keys = seen.keys + last.keys
        for (k in keys) {
            val now = seen[k] ?: ""
            if (now == (last[k] ?: "")) continue
            last[k] = now
            if (now.isNotEmpty()) distinct.getOrPut(k) { linkedSetOf() }.let { if (it.size < 200) it += now }
            changes.addLast(Change(nowMs, posMs, k, now))
            if (changes.size > 400) changes.removeFirst()
        }
    }

    @Synchronized fun clear() {
        events = 0; eventTypes.clear(); silentViews.clear(); bounds.clear(); last.clear(); distinct.clear(); changes.clear()
    }

    /** The view whose text changed into the most different values is the likely subtitle view. */
    @Synchronized fun report(): String = buildString {
        appendLine("LinguaFlix 자막 읽기 시험 2 (spike-a11y, 넷플릭스 화면만)")
        appendLine("접근성 연결: ${if (connected) "예" else "아니오"} · 이벤트 ${events}개 ${eventTypes}")
        val ranked = distinct.entries.sortedByDescending { it.value.size }
        appendLine("글자가 바뀐 화면 요소 (많이 바뀐 순):")
        ranked.take(10).forEach { (k, v) ->
            appendLine("- $k: ${v.size}가지 · 위치 ${bounds[k]} · 예: ${v.toList().takeLast(5).joinToString(" | ").take(220)}")
        }
        if (ranked.isEmpty()) appendLine("- 없음")
        appendLine("글자 없는 화면 요소: ${silentViews.entries.sortedByDescending { it.value }.take(12).joinToString { it.key }}")
        // Time-like boxes (08:43) change often too; skip them when picking candidates.
        val clock = Regex("""^[\d:]+$""")
        ranked.filter { (_, v) -> v.none { clock.matches(it) } }.take(2).forEach { (best, _) ->
            appendLine("후보 '$best'의 최근 변화 (재생 위치 · 글자):")
            changes.filter { it.key == best }.takeLast(20).forEach {
                appendLine("  ${if (it.posMs >= 0) PlaybackMath.format(it.posMs) + "." + (it.posMs % 1000 / 100) else "?"}  ${it.text.ifEmpty { "(사라짐)" }.take(80)}")
            }
        }
    }
}
