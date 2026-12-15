package app.linguaflix.subtitle

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Turns a downloaded file into subtitle lines: SRT, VTT, SMI, also zipped or gzipped. When it can't,
 * says why in plain Korean (a web page saved as .srt, an ASS file, no timing lines…).
 */
object SubtitleFile {
    sealed interface Result {
        data class Ok(val cues: List<Cue>) : Result
        data class Problem(val message: String) : Result
    }

    private const val MAX_BYTES = 20 * 1024 * 1024
    private val SUBTITLE_NAME = Regex("""\.(srt|vtt|smi|sami)$""", RegexOption.IGNORE_CASE)

    fun read(fileName: String, bytes: ByteArray, lang: String): Result {
        if (bytes.isEmpty()) return Result.Problem("빈 파일이에요. 다시 받아 주세요.")
        var data = bytes
        var name = fileName
        if (isZip(data)) {
            val inner = fromZip(data) ?: return Result.Problem("압축(ZIP) 파일 안에 SRT·VTT·SMI 자막이 없어요.")
            name = inner.first; data = inner.second
        }
        if (isGzip(data)) data = runCatching { readCapped(GZIPInputStream(ByteArrayInputStream(data))) }.getOrNull()
            ?: return Result.Problem("압축(GZ) 파일을 풀지 못했어요. 다시 받아 주세요.")

        val text = SubtitleDecoder.decode(data, lang).trimStart(Char(0xFEFF))
        val head = text.trimStart().take(400).lowercase()
        if (head.contains("<sami")) {
            val cues = SamiParser.parse(text, lang)
            return if (cues.isNotEmpty()) Result.Ok(cues) else Result.Problem("SMI 자막에서 문장을 찾지 못했어요.")
        }
        if (head.startsWith("<!doctype") || head.startsWith("<html") || head.contains("<head>")) {
            return Result.Problem("자막이 아니라 웹페이지(HTML)가 저장됐어요. 사이트에서 '다운로드' 버튼으로 다시 받아 주세요.")
        }
        if (head.contains("[script info]") || text.contains("[Events]")) {
            return Result.Problem("ASS/SSA 자막은 아직 못 읽어요. 같은 자막의 SRT 파일을 받아 주세요.")
        }
        val cues = SubtitleParser.parse(name, text)
        if (cues.isNotEmpty()) return Result.Ok(cues)
        val start = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(3).joinToString(" / ").take(80)
        return Result.Problem("자막 시간 줄(00:00:01,000 --> 00:00:02,000)을 찾지 못했어요. 파일 첫 부분: “$start”")
    }

    private fun isZip(b: ByteArray) = b.size >= 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() && b[2] == 3.toByte() && b[3] == 4.toByte()
    private fun isGzip(b: ByteArray) = b.size >= 2 && b[0] == 0x1f.toByte() && b[1] == 0x8b.toByte()

    /** The largest subtitle file in the archive (skipping macOS "._" leftovers). */
    private fun fromZip(bytes: ByteArray): Pair<String, ByteArray>? = runCatching {
        var best: Pair<String, ByteArray>? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val base = e.name.substringAfterLast('/')
                if (e.isDirectory || e.name.startsWith("__MACOSX/") || base.startsWith("._") || !SUBTITLE_NAME.containsMatchIn(base)) continue
                val data = readCapped(z)
                if (best == null || data.size > best!!.second.size) best = base to data
            }
        }
        best
    }.getOrNull()

    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            require(out.size() <= MAX_BYTES) { "too large" }
        }
        return out.toByteArray()
    }
}
