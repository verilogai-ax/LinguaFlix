package app.linguaflix.ui

import android.content.Context

/** User settings, kept only on this phone (SharedPreferences "settings"). */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var seekStepMs: Long
        get() = prefs.getLong("seek_step_ms", 5000)
        set(v) = prefs.edit().putLong("seek_step_ms", v).apply()

    /** null = repeat forever. */
    var repeatTotal: Int?
        get() = prefs.getInt("repeat_total", 5).takeIf { it > 0 }
        set(v) = prefs.edit().putInt("repeat_total", v ?: 0).apply()

    /** "방금 N초 다시 듣기" length, used when there is no subtitle line. */
    var replayMs: Long
        get() = prefs.getLong("replay_ms", 4000)
        set(v) = prefs.edit().putLong("replay_ms", v).apply()

    var translateOn: Boolean
        get() = prefs.getBoolean("translate_on", false)
        set(v) = prefs.edit().putBoolean("translate_on", v).apply()

    var abSnap: Boolean
        get() = prefs.getBoolean("ab_snap", true)
        set(v) = prefs.edit().putBoolean("ab_snap", v).apply()

    /** en, ja or zh. */
    var learnLang: String
        get() = prefs.getString("learn_lang", "en") ?: "en"
        set(v) = prefs.edit().putString("learn_lang", v).apply()

    /** "sentence" = 탭하면 문장(자막 파일)/방금 N초, "hold" = 누르고 있는 동안이 반복 구간. */
    var repeatStyle: String
        get() = prefs.getString("repeat_style", "sentence") ?: "sentence"
        set(v) = prefs.edit().putString("repeat_style", v).apply()

    /** Show LinguaFlix's own subtitle line on screen (off = Netflix's subtitle only; repeat still uses the file). */
    var showSubtitle: Boolean
        get() = prefs.getBoolean("show_subtitle", true)
        set(v) = prefs.edit().putBoolean("show_subtitle", v).apply()

    /** The "자막 파일이 있으면 …" hint is shown once. */
    var replayHintShown: Boolean
        get() = prefs.getBoolean("replay_hint_shown", false)
        set(v) = prefs.edit().putBoolean("replay_hint_shown", v).apply()

    /** LinguaFlix subtitle text size (sp). */
    var subtitleSizeSp: Int
        get() = prefs.getInt("subtitle_size_sp", DEFAULT_SUBTITLE_SP).coerceIn(MIN_SUBTITLE_SP, MAX_SUBTITLE_SP)
        set(v) = prefs.edit().putInt("subtitle_size_sp", v.coerceIn(MIN_SUBTITLE_SP, MAX_SUBTITLE_SP)).apply()

    /** The Netflix title the study window last loaded; a shared subtitle file goes to this title. */
    var lastTitle: String?
        get() = prefs.getString("last_title", null)?.takeIf { it.isNotBlank() }
        set(v) = prefs.edit().putString("last_title", v).apply()

    var apiKey: String?
        get() = prefs.getString("os_api_key", null)?.takeIf { it.isNotBlank() }
        set(v) = prefs.edit().putString("os_api_key", v?.trim()).apply()

    companion object {
        const val DEFAULT_SUBTITLE_SP = 22
        const val MIN_SUBTITLE_SP = 14
        const val MAX_SUBTITLE_SP = 36
        const val SUBTITLE_SP_STEP = 2
        val SUBTITLE_SIZES = linkedMapOf(18 to "작게", 22 to "보통", 26 to "크게", 30 to "아주 크게")
        val REPLAY_LENGTHS = listOf(3000L, 4000L, 6000L)
        val SEEK_STEPS = listOf(3000L, 5000L, 10000L)
        val REPEAT_TOTALS = listOf(1, 3, 5, null)
        val REPEAT_STYLES = linkedMapOf("sentence" to "문장 단위", "hold" to "누르고 있기")
        val LANGS = linkedMapOf("en" to "영어", "ja" to "일본어", "zh" to "중국어")
    }
}
