package app.linguaflix.subtitle

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Subtitle files come in many encodings; Japanese and Chinese ones are often not UTF-8. */
object SubtitleDecoder {
    fun decode(bytes: ByteArray, lang: String): String {
        bomCharset(bytes)?.let { (charset, skip) -> return String(bytes, skip, bytes.size - skip, charset) }
        strict(bytes, Charsets.UTF_8)?.let { return it }
        val fallbacks = when (lang) {
            "ja" -> listOf("Shift_JIS", "EUC-JP")
            "zh" -> listOf("GB18030", "Big5")
            else -> listOf("windows-1252")
        }
        for (name in fallbacks) strict(bytes, Charset.forName(name))?.let { return it }
        return String(bytes, Charset.forName(fallbacks.first()))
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
