package app.astronium.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppUpdaterTest {
    @Test
    fun readsTheApkAndDigestFromARelease() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/eddydktslorp/Astronium/releases/tag/v1.2.0",
              "assets": [
                {"name": "astronium-desktop-1.2.0-windows-x64.exe", "browser_download_url": "https://example.invalid/desktop.exe"},
                {"name": "astronium-1.2.0-android-debug.apk", "browser_download_url": "https://example.invalid/astronium.apk",
                 "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}
              ]
            }
        """.trimIndent()

        val release = AppUpdater.parseRelease(json)

        assertEquals("1.2.0", release?.version)
        assertEquals("https://example.invalid/astronium.apk", release?.apkUrl)
        assertEquals("a".repeat(64), release?.sha256)
        assertNull(AppUpdater.parseRelease("""{"tag_name":"v1.2.0","assets":[]}"""))
        assertTrue(AppUpdater.isNewer("1.2.0", "1.0.0"))
        assertFalse(AppUpdater.isNewer("1.0.0", "1.0.0"))
        assertTrue(AppUpdater.isNewer("1.0.9", "1.0.0"))
    }
}
