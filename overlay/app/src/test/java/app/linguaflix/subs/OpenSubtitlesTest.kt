package app.linguaflix.subs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSubtitlesTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun searchUrlEncodesAndMapsLanguage() {
        assertEquals("https://api.opensubtitles.com/api/v1/subtitles?languages=en&query=the+office+s02e01", OpenSubtitlesApi.searchUrl("The Office S02E01", "en"))
        assertTrue(OpenSubtitlesApi.searchUrl("x", "zh").contains("languages=zh-cn,zh-tw&"))
        assertTrue(OpenSubtitlesApi.searchUrl("ハイキュー!!", "ja").contains("query=%E3%83%8F"))
    }
    @Test fun parsesSearchSortedByDownloads() {
        val r = OpenSubtitlesApi.parseSearch(resource("os-search.json"))
        assertEquals(listOf(900, 50), r.map { it.downloads }); assertEquals(11111L, r[0].fileId)
        assertEquals("The Office 2x01.srt", r[0].fileName)
    }
    @Test fun parsesDownloadLink() = assertEquals("https://dl.example/abc.srt", OpenSubtitlesApi.parseDownloadLink(resource("os-download.json")))
    @Test fun describesErrors() {
        assertTrue(OpenSubtitlesApi.describeError(null, hasKey = false).contains("API 키"))
        assertTrue(OpenSubtitlesApi.describeError(401, true).contains("키가 올바르지"))
        assertTrue(OpenSubtitlesApi.describeError(406, true).contains("오늘 다운로드 한도"))
        assertTrue(OpenSubtitlesApi.describeError(429, true).contains("오늘 다운로드 한도"))
        assertTrue(OpenSubtitlesApi.describeError(null, true).contains("인터넷"))
        assertTrue(OpenSubtitlesApi.describeError(500, true).contains("파일에서 선택"))
    }
    @Test fun downloadBodyIsJson() = assertEquals("{\"file_id\":11111}", OpenSubtitlesApi.downloadBody(11111))
    @Test fun emptySearchIsEmptyList() = assertEquals(emptyList<SubtitleResult>(), OpenSubtitlesApi.parseSearch("{\"data\":[]}"))

    @Test fun unexpectedResponsesBecomeOpenSubtitlesErrors() {
        assertThrows(OpenSubtitlesException::class.java) { OpenSubtitlesApi.parseSearch("<html>busy</html>") }
        assertThrows(OpenSubtitlesException::class.java) { OpenSubtitlesApi.parseDownloadLink("{\"message\":\"quota\"}") }
    }
}
