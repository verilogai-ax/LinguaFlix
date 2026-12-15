package app.linguaflix.subtitle

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleDecoderTest {
    @Test fun decodesUtf8WithBom() =
        assertEquals("こんにちは", SubtitleDecoder.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "こんにちは".toByteArray(), "ja"))

    @Test fun decodesShiftJisForJapanese() =
        assertEquals("漢字を読む", SubtitleDecoder.decode("漢字を読む".toByteArray(charset("Shift_JIS")), "ja"))

    @Test fun decodesGbkForChinese() =
        assertEquals("你好世界", SubtitleDecoder.decode("你好世界".toByteArray(charset("GB18030")), "zh"))

    @Test fun decodesUtf16LeBom() =
        assertEquals("Hi", SubtitleDecoder.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hi".toByteArray(Charsets.UTF_16LE), "en"))

    @Test fun plainUtf8Passes() = assertEquals("café", SubtitleDecoder.decode("café".toByteArray(), "en"))
}
