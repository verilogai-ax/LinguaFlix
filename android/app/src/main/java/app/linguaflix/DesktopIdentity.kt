package app.linguaflix

import androidx.webkit.UserAgentMetadata

/**
 * One consistent desktop identity. Netflix sends mobile browsers to the app, so we present
 * as Chrome on Windows; the client hints (Sec-CH-UA-*, navigator.userAgentData) must say the
 * same thing, or the page sees "Windows" in one place and "Android WebView" in another.
 */
object DesktopIdentity {
    const val CHROME_MAJOR = "143"
    private const val CHROME_FULL = "$CHROME_MAJOR.0.0.0"

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/$CHROME_FULL Safari/537.36"

    fun userAgentMetadata(): UserAgentMetadata = UserAgentMetadata.Builder()
        .setBrandVersionList(
            listOf(
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Google Chrome").setMajorVersion(CHROME_MAJOR).setFullVersion(CHROME_FULL).build(),
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Chromium").setMajorVersion(CHROME_MAJOR).setFullVersion(CHROME_FULL).build(),
                UserAgentMetadata.BrandVersion.Builder()
                    .setBrand("Not_A Brand").setMajorVersion("24").setFullVersion("24.0.0.0").build(),
            ),
        )
        .setFullVersion(CHROME_FULL)
        .setPlatform("Windows")
        .setPlatformVersion("15.0.0")
        .setArchitecture("x86")
        .setBitness(64)
        .setMobile(false)
        .setModel("")
        .build()
}
