package app.linguaflix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopIdentityTest {
    @Test
    fun clientHintsMatchDesktopWindowsChrome() {
        val m = DesktopIdentity.userAgentMetadata()
        assertEquals("Windows", m.platform)
        assertFalse(m.isMobile)
        assertTrue(m.brandVersionList.any { it.brand == "Google Chrome" && it.majorVersion == DesktopIdentity.CHROME_MAJOR })
        assertTrue(m.brandVersionList.none { it.brand.contains("WebView") })
    }

    @Test
    fun userAgentStringUsesSameChromeVersion() {
        assertTrue(DesktopIdentity.USER_AGENT.contains("Windows NT 10.0"))
        assertTrue(DesktopIdentity.USER_AGENT.contains("Chrome/${DesktopIdentity.CHROME_MAJOR}.0.0.0"))
    }
}
