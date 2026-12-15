package app.linguaflix

/**
 * Decides where a navigation goes. Web pages stay in our WebView; schemes that would
 * hand off to the Netflix app or the Play Store (intent:, nflx:, market:) are blocked,
 * otherwise login redirects open the Netflix app instead of continuing here.
 */
object NavigationPolicy {
    enum class Decision { LOAD_IN_WEBVIEW, BLOCK }

    fun decide(url: String): Decision {
        val scheme = url.substringBefore(':', missingDelimiterValue = "").lowercase()
        return if (scheme == "http" || scheme == "https") Decision.LOAD_IN_WEBVIEW else Decision.BLOCK
    }
}
