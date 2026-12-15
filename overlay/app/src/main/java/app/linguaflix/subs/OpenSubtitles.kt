package app.linguaflix.subs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SubtitleResult(val fileId: Long, val fileName: String, val language: String, val release: String, val downloads: Int)

class OpenSubtitlesException(val httpCode: Int?) : IOException("OpenSubtitles failed: ${httpCode ?: "network"}")

object OpenSubtitlesApi {
    const val BASE = "https://api.opensubtitles.com/api/v1"
    private val languageCodes = mapOf("en" to "en", "ja" to "ja", "zh" to "zh-cn,zh-tw")

    /** Parameters sorted alphabetically and lowercase, as the API asks (otherwise it redirects). */
    fun searchUrl(query: String, lang: String): String {
        val q = URLEncoder.encode(query.lowercase().trim(), "UTF-8")
        return "$BASE/subtitles?languages=${languageCodes[lang] ?: lang}&query=$q"
    }

    fun parseSearch(json: String): List<SubtitleResult> = parsing { parseSearchJson(json) }

    private fun parseSearchJson(json: String): List<SubtitleResult> {
        val data = JSONObject(json).optJSONArray("data") ?: return emptyList()
        val results = mutableListOf<SubtitleResult>()
        for (i in 0 until data.length()) {
            val attrs = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
            val file = attrs.optJSONArray("files")?.optJSONObject(0) ?: continue
            results += SubtitleResult(
                fileId = file.optLong("file_id"),
                fileName = file.optString("file_name", "subtitle.srt"),
                language = attrs.optString("language"),
                release = attrs.optString("release"),
                downloads = attrs.optInt("download_count"),
            )
        }
        return results.sortedByDescending { it.downloads }
    }

    fun downloadBody(fileId: Long): String = JSONObject().put("file_id", fileId).toString()

    fun parseDownloadLink(json: String): String = parsing { JSONObject(json).getString("link") }

    /** A 200 answer that is not the JSON we expect is a server problem, not a crash. */
    private fun <T> parsing(block: () -> T): T = try {
        block()
    } catch (e: org.json.JSONException) {
        throw OpenSubtitlesException(UNEXPECTED_RESPONSE)
    }

    const val UNEXPECTED_RESPONSE = -1

    fun describeError(httpCode: Int?, hasKey: Boolean): String = when {
        !hasKey -> "자동 검색을 쓰려면 설정에서 OpenSubtitles API 키를 넣어 주세요. 지금은 파일에서 선택할 수 있어요."
        httpCode == 401 || httpCode == 403 -> "API 키가 올바르지 않아요. 설정에서 확인하거나 파일에서 선택해 주세요."
        httpCode == 406 || httpCode == 429 -> "오늘 다운로드 한도를 다 썼어요. 내일 다시 하거나 파일에서 선택해 주세요."
        httpCode == null -> "인터넷 연결을 확인해 주세요. 파일에서 선택할 수도 있어요."
        else -> "자막 서버에 문제가 있어요($httpCode). 잠시 후 다시 하거나 파일에서 선택해 주세요."
    }
}

class OpenSubtitlesClient(private val apiKey: String) {
    suspend fun search(query: String, lang: String): List<SubtitleResult> =
        OpenSubtitlesApi.parseSearch(request(OpenSubtitlesApi.searchUrl(query, lang), null).decodeToString())

    suspend fun download(fileId: Long): ByteArray {
        val meta = request("${OpenSubtitlesApi.BASE}/download", OpenSubtitlesApi.downloadBody(fileId)).decodeToString()
        return request(OpenSubtitlesApi.parseDownloadLink(meta), null, withKey = false)
    }

    private suspend fun request(url: String, postBody: String?, withKey: Boolean = true): ByteArray = withContext(Dispatchers.IO) {
        val conn = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw OpenSubtitlesException(null)
        }
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "LinguaFlix v0.1")
            if (withKey) {
                conn.setRequestProperty("Api-Key", apiKey)
                conn.setRequestProperty("Accept", "application/json")
            }
            if (postBody != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(postBody.toByteArray()) }
            }
            val code = conn.responseCode
            if (code !in 200..299) throw OpenSubtitlesException(code)
            conn.inputStream.use { it.readBytes() }
        } catch (e: OpenSubtitlesException) {
            throw e
        } catch (e: Exception) {
            throw OpenSubtitlesException(null)
        } finally {
            conn.disconnect()
        }
    }
}
