package app.linguaflix.playback

/** Last [capacity] repeat events ("12:03.4 반복 시작 …"), copied by the user when repeat misbehaves. */
class RepeatLog(private val capacity: Int = 50) {
    private val lines = ArrayDeque<String>()

    @Synchronized fun add(atPosMs: Long, event: String) {
        lines.addLast("${PlaybackMath.formatTenths(atPosMs)} $event")
        while (lines.size > capacity) lines.removeFirst()
    }

    @Synchronized fun text(): String = lines.joinToString("\n")
}
