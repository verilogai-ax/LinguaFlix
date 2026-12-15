package app.linguaflix

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationPolicyTest {
    @Test
    fun webPagesStayInWebView() {
        assertEquals(NavigationPolicy.Decision.LOAD_IN_WEBVIEW, NavigationPolicy.decide("https://www.netflix.com/browse"))
        assertEquals(NavigationPolicy.Decision.LOAD_IN_WEBVIEW, NavigationPolicy.decide("https://www.netflix.com/kr/login"))
        assertEquals(NavigationPolicy.Decision.LOAD_IN_WEBVIEW, NavigationPolicy.decide("http://netflix.com/"))
    }

    @Test
    fun appOpeningSchemesAreBlocked() {
        assertEquals(NavigationPolicy.Decision.BLOCK, NavigationPolicy.decide("intent://www.netflix.com/browse#Intent;scheme=https;package=com.netflix.mediaclient;end"))
        assertEquals(NavigationPolicy.Decision.BLOCK, NavigationPolicy.decide("nflx://www.netflix.com/browse"))
        assertEquals(NavigationPolicy.Decision.BLOCK, NavigationPolicy.decide("market://details?id=com.netflix.mediaclient"))
    }

    @Test
    fun schemeCheckIsCaseInsensitive() {
        assertEquals(NavigationPolicy.Decision.LOAD_IN_WEBVIEW, NavigationPolicy.decide("HTTPS://www.netflix.com/"))
        assertEquals(NavigationPolicy.Decision.BLOCK, NavigationPolicy.decide("NFLX://x"))
    }
}
