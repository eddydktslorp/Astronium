package app.astronium.mobile.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupCryptoTest {
    /** Envelope produced by the Rust `encrypt_backup` function. */
    private val rustVector = """
        {
          "format": "astronium-encrypted-backup",
          "version": 1,
          "kdf": "PBKDF2-HMAC-SHA256",
          "iterations": 210000,
          "salt": "ToNwKb8wMk//xpoqVt6sXQ==",
          "cipher": "AES-256-GCM",
          "nonce": "iXmJguwabhowNpqF",
          "ciphertext": "9WNHgpNw60Kz95RLXO7Lionftb9cPNsoY0QcE8SKw5q0TRQ0rNVvloVwPmSfZDxJd7FVLu0cjyxy4HXPzRs8EYNqUTMpF5gvZYh2fmdWeIHQYEwDyPy4ZZfud72kQCzyeCQc/EBf1vfFd0OMsu4En5ewa0q4YwXU5WXOBNRD0w=="
        }
    """.trimIndent()

    @Test
    fun decryptsAnEnvelopeProducedByTheDesktopClient() {
        val plain = BackupCrypto.decrypt(rustVector, "vector-secret-123")
        assertTrue(plain.contains("\"format\":\"astronium-backup\""))
        assertTrue(plain.contains("\"exported_at\":\"2026-12-30T00:00:00Z\""))
    }

    @Test
    fun roundTripsAndDoesNotLeaveThePlaintextVisible() {
        val plain = """{"format":"astronium-backup","version":1,"nota":"diario privado"}"""
        val encrypted = BackupCrypto.encrypt(plain, "una contraseña larga")
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertFalse(encrypted.contains("diario privado"))
        assertEquals(plain, BackupCrypto.decrypt(encrypted, "una contraseña larga"))
    }

    @Test
    fun rejectsWrongPasswordAndTamperedCiphertext() {
        val encrypted = BackupCrypto.encrypt("hola privado", "contraseña correcta")
        assertThrows { BackupCrypto.decrypt(encrypted, "contraseña incorrecta") }

        val tampered = encrypted.replace(
            "\"ciphertext\": \"",
            "\"ciphertext\": \"AAAA"
        )
        assertThrows { BackupCrypto.decrypt(tampered, "contraseña correcta") }
    }

    @Test
    fun rejectsShortPasswords() {
        assertThrows { BackupCrypto.encrypt("{}", "corta") }
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        throw AssertionError("Se esperaba IllegalArgumentException")
    }
}
