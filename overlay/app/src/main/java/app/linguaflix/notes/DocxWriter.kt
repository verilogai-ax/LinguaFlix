package app.linguaflix.notes

import app.linguaflix.playback.PlaybackMath
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Writes the repeated sentences as a small Word (.docx) file, grouped by work. */
object DocxWriter {
    fun build(notes: List<StudyNote>, nowMs: Long): ByteArray {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA)
        val body = StringBuilder()
        body.append(p("LinguaFlix 5번 반복한 문장", size = 36, bold = true))
        body.append(p("${day.format(Date(nowMs))} · ${notes.size}문장", size = 20, color = "888888"))
        for ((title, group) in notes.groupBy { it.title }) {
            body.append(p(""))
            body.append(p(title, size = 28, bold = true, color = "2F6FED"))
            for (n in group) {
                body.append(p(n.text.ifBlank { "(자막 없음 · 시간으로 찾아 보세요)" }, size = 26, bold = true))
                n.korean?.takeIf { it.isNotBlank() }?.let { body.append(p(it, size = 24, color = "555555")) }
                body.append(p("${PlaybackMath.formatTenths(n.startMs)} → ${PlaybackMath.formatTenths(n.endMs)} · ${n.repeats}번 반복 · ${day.format(Date(n.savedAt))}", size = 18, color = "999999"))
            }
        }
        val document = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>"""
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", CONTENT_TYPES)
            put("_rels/.rels", RELS)
            put("word/document.xml", document)
        }
        return out.toByteArray()
    }

    private fun p(text: String, size: Int = 24, bold: Boolean = false, color: String? = null): String {
        val props = buildString {
            append("""<w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Malgun Gothic"/>""")
            if (bold) append("<w:b/>")
            if (color != null) append("""<w:color w:val="$color"/>""")
            append("""<w:sz w:val="$size"/><w:szCs w:val="$size"/>""")
        }
        val runs = text.split('\n').joinToString("<w:br/>") { """<w:t xml:space="preserve">${xml(it)}</w:t>""" }
        return """<w:p><w:pPr><w:spacing w:after="80"/></w:pPr><w:r><w:rPr>$props</w:rPr>$runs</w:r></w:p>"""
    }

    private fun xml(s: String) = buildString {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c < ' ' && c != '\t' -> {}  // XML 1.0 forbids other control characters
            else -> append(c)
        }
    }

    private const val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>"""

    private const val RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""
}
