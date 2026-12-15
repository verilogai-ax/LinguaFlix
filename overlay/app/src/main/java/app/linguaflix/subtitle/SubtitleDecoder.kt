package app.linguaflix.subtitle

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Subtitle files come in many encodings; Japanese and Chinese ones are often not UTF-8. */
object SubtitleDecoder {
    fun decode(bytes: ByteArray, lang: String): String {
        bomCharset(bytes)?.let { (charset, skip) -> return String(bytes, skip, bytes.size - skip, charset) }
        utf16WithoutBom(bytes)?.let { return String(bytes, it) }
        strict(bytes, Charsets.UTF_8)?.let { return it }
        val fallbacks = when (lang) {
            "ja" -> listOf("windows-31j", "Shift_JIS", "EUC-JP")
            "zh" -> listOf("GB18030", "Big5")
            else -> listOf("windows-1252")
        }.filter { Charset.isSupported(it) }.map { Charset.forName(it) }
        // Several legacy encodings accept each other's bytes (GB18030 reads Big5, Shift_JIS reads
        // EUC-JP as half-width katakana), so take the reading with the most everyday characters.
        val readings = fallbacks.mapNotNull { strict(bytes, it) }
        return readings.maxByOrNull(::score) ?: String(bytes, fallbacks.first())
    }

    private fun score(text: String): Int = text.count { it in COMMON || it in '\u3041'..'\u309F' }

    /** Very frequent Chinese/Japanese characters, simplified and traditional forms. */
    private val COMMON: Set<Char> = (
        "的一是不了人我在有他这這个個们們来來到时時大地为為子中你说說生国國年着著就那和要她出也得里裡后後" +
            "自以会會家可下而过過天去能对對小多然于於心学學么麼之都好看起发發当當没沒成只如事把还還用第样樣" +
            "道想作种種开開美总總从從无無情己面最女但现現前些所同日手又行意动動方期它头頭经經长長儿兒回位分" +
            "爱愛老因很给給名法间間知世什两兩次使身者被高已亲親其进進此话話常与與活正感见見明问問力理点點" +
            "文几幾定本公特做外孩相西果走将將月十实實向声聲车車全信重三机機工物气氣每并並别別真打太新比才" +
            "再书書部水像眼等体體加电電主界门門利海受听聽表少先口由死安写寫性马馬光白或住难難望教命花结結" +
            "乐樂色吗嗎吧呢啊今校气氣私人日本語言今何見行来時間"
        ).toSet()

    /** UTF-16 saved without a BOM: every other byte of plain text is zero. */
    private fun utf16WithoutBom(b: ByteArray): Charset? {
        val n = minOf(b.size, 4000) / 2 * 2
        if (n < 8) return null
        var evenZero = 0; var oddZero = 0
        for (i in 0 until n) if (b[i] == 0.toByte()) { if (i % 2 == 0) evenZero++ else oddZero++ }
        val half = n / 2
        return when {
            oddZero > half * 0.3 && evenZero < half * 0.05 -> Charsets.UTF_16LE
            evenZero > half * 0.3 && oddZero < half * 0.05 -> Charsets.UTF_16BE
            else -> null
        }
    }

    private fun bomCharset(b: ByteArray): Pair<Charset, Int>? = when {
        b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte() -> Charsets.UTF_8 to 3
        b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> Charsets.UTF_16LE to 2
        b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> Charsets.UTF_16BE to 2
        else -> null
    }

    private fun strict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        null
    }
}
