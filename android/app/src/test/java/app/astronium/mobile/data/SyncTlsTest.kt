package app.astronium.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SyncTlsTest {
    private val fingerprint =
        "493f317133d243af445bac0d48a0d36db1bc7d29487890cdd30e0d80d2a992fa"

    @Test
    fun securityCodeUsesTheFirstFourGroupsLikeTheDesktop() {
        assertEquals("493F 3171 33D2 43AF", SyncApi.securityCode(fingerprint))
        assertEquals(
            "493F 3171 33D2 43AF",
            SyncApi.normalizeSecurityCode(" 493f 3171-33d2 43af ")
        )
    }

    @Test
    fun securityCodeRejectsShortOrNonHexadecimalInput() {
        assertThrows(IllegalArgumentException::class.java) {
            SyncApi.normalizeSecurityCode("493F 3171")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SyncApi.normalizeSecurityCode("493F 3171 33D2 43AZ")
        }
    }

    @Test
    fun baseUrlRequiresHttpsAndRemovesTrailingSlash() {
        assertEquals(
            "https://192.168.1.10:39731",
            SyncApi.normalizeBase("192.168.1.10:39731/")
        )
        assertThrows(IllegalArgumentException::class.java) {
            SyncApi.normalizeBase("http://192.168.1.10:39731")
        }
    }

    @Test
    fun pinMustBeSixtyFourHexadecimalCharacters() {
        assertEquals(fingerprint, SyncApi.normalizePin(fingerprint.uppercase()))
        assertThrows(IllegalArgumentException::class.java) {
            SyncApi.normalizePin("493F 3171")
        }
    }
}
