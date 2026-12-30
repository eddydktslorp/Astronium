package app.astronium.mobile.data

import org.json.JSONObject
import java.security.SecureRandom
import java.security.spec.InvalidKeySpecException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-encrypted backup envelope, interoperable with
 * `astronium_protocol::backup_crypto` in the desktop Rust client.
 *
 * PBKDF2-HMAC-SHA256 (210,000 iterations) derives a 256-bit key. AES-256-GCM
 * protects the UTF-8 backup text with a random nonce and an authenticated
 * format label as additional data. The password is never stored.
 */
object BackupCrypto {
    const val FORMAT = "astronium-encrypted-backup"
    const val VERSION = 1
    const val KDF = "PBKDF2-HMAC-SHA256"
    const val ITERATIONS = 210_000
    const val CIPHER = "AES-256-GCM"
    const val MIN_PASSWORD_LENGTH = 8
    private val AAD = "astronium-encrypted-backup:v1".toByteArray(Charsets.UTF_8)

    fun isEncrypted(text: String): Boolean = try {
        JSONObject(text).optString("format") == FORMAT
    } catch (_: Exception) {
        false
    }

    fun encrypt(plaintext: String, password: String): String {
        if (password.length < MIN_PASSWORD_LENGTH) {
            throw IllegalArgumentException("Usa una contraseña de al menos $MIN_PASSWORD_LENGTH caracteres.")
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(deriveKey(password, salt, ITERATIONS), "AES"),
            GCMParameterSpec(128, nonce)
        )
        cipher.updateAAD(AAD)
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("kdf", KDF)
            put("iterations", ITERATIONS)
            put("salt", Base64.getEncoder().encodeToString(salt))
            put("cipher", CIPHER)
            put("nonce", Base64.getEncoder().encodeToString(nonce))
            put("ciphertext", Base64.getEncoder().encodeToString(ciphertext))
        }.toString(2)
    }

    fun decrypt(text: String, password: String): String {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw IllegalArgumentException("El archivo no tiene el formato de una copia cifrada de Astronium.")
        }
        if (root.optString("format") != FORMAT || root.optInt("version", -1) != VERSION) {
            throw IllegalArgumentException("La copia usa un formato de cifrado que esta versión todavía no entiende.")
        }
        if (root.optString("kdf") != KDF || root.optString("cipher") != CIPHER) {
            throw IllegalArgumentException("La copia usa un cifrado que esta versión no puede abrir.")
        }
        val iterations = root.optInt("iterations", 0)
        if (iterations <= 0 || iterations > 2_000_000) {
            throw IllegalArgumentException("La copia cifrada tiene un número de iteraciones no admitido.")
        }
        val salt = decode(root.optString("salt"), "La sal de la copia cifrada no es válida.")
        val nonce = decode(root.optString("nonce"), "El nonce de la copia cifrada no es válido.")
        val ciphertext = decode(root.optString("ciphertext"), "El contenido cifrado no es base64 válido.")
        if (salt.isEmpty() || nonce.size != 12) {
            throw IllegalArgumentException("La copia cifrada tiene parámetros con un tamaño no admitido.")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(deriveKey(password, salt, iterations), "AES"),
            GCMParameterSpec(128, nonce)
        )
        cipher.updateAAD(AAD)
        val plaintext = try {
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            throw IllegalArgumentException("La contraseña no es correcta o la copia está dañada.")
        }
        return String(plaintext, Charsets.UTF_8)
    }

    private fun decode(value: String, message: String): ByteArray = try {
        Base64.getDecoder().decode(value)
    } catch (_: IllegalArgumentException) {
        throw IllegalArgumentException(message)
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): ByteArray {
        return try {
            val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
            try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        } catch (_: InvalidKeySpecException) {
            throw IllegalArgumentException("No se pudo derivar la clave de la copia cifrada.")
        }
    }
}
