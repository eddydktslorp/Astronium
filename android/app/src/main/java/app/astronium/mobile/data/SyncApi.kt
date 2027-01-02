package app.astronium.mobile.data

import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class PairingQr(
    val baseUrl: String,
    val code: String,
    val securityCode: String
)

data class SyncReply(val body: JSONObject, val etag: String?)
data class SyncPollResult(val notModified: Boolean, val body: JSONObject?, val etag: String?)

/**
 * HTTPS client for the desktop LAN host. The host uses a self-signed certificate; the
 * certificate SHA-256 pin is compared with the security code shown on both screens and
 * then stored with the pairing. Every later request presents only that exact certificate.
 */
object SyncApi {
    private val pinnedFactories = ConcurrentHashMap<String, SSLSocketFactory>()

    fun normalizeBase(raw: String): String {
        var value = raw.trim()
        if (value.isBlank()) throw IllegalArgumentException("Escribe la dirección del portátil.")
        if (value.startsWith("http://", ignoreCase = true)) {
            throw IllegalArgumentException(
                "Esta versión cifra la conexión: usa la dirección https:// que muestra el portátil."
            )
        }
        if (!value.startsWith("https://", ignoreCase = true)) {
            value = "https://$value"
        }
        return value.trimEnd('/')
    }

    /** The short code shown as four groups of four hex characters. */
    fun securityCode(fingerprint: String): String {
        val clean = normalizePin(fingerprint).take(16).uppercase()
        return clean.chunked(4).joinToString(" ")
    }

    /** Letters, digits and grouping spaces are accepted; case does not matter. */
    fun normalizeSecurityCode(raw: String): String {
        val clean = raw.trim().uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
        if (clean.length != 16) {
            throw IllegalArgumentException("El código de seguridad TLS tiene 16 caracteres hexadecimales.")
        }
        return clean.chunked(4).joinToString(" ")
    }

    fun normalizePin(raw: String): String {
        val clean = raw.trim().lowercase().filter { it in '0'..'9' || it in 'a'..'f' }
        if (clean.length != 64) throw IllegalArgumentException("La huella TLS no es válida.")
        return clean
    }

    fun parsePairingQr(raw: String): PairingQr {
        val item = try {
            JSONObject(raw.trim())
        } catch (_: Exception) {
            throw IllegalArgumentException("Este QR no es de emparejamiento de Astronium.")
        }
        if (item.optString("type") != "astronium-pair" || item.optInt("version", 0) != 1) {
            throw IllegalArgumentException("Este QR no es de emparejamiento de Astronium.")
        }
        val base = normalizeBase(item.optString("url"))
        val code = item.optString("code").trim()
        if (!Regex("\\d{6}").matches(code)) {
            throw IllegalArgumentException("El QR no tiene un código de emparejamiento válido.")
        }
        val security = try {
            normalizeSecurityCode(item.optString("security"))
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("El QR no tiene un código de seguridad TLS válido.")
        }
        return PairingQr(base, code, security)
    }

    /**
     * Reads the certificate presented by the host without sending application data.
     * Pairing checks it against the code the person copied from the desktop and then
     * uses a pinned connection for the pair request itself.
     */
    fun probeFingerprint(baseUrl: String): String {
        requireHttps(baseUrl)
        val connection = (URL("$baseUrl/api/ping").openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 12_000
            sslSocketFactory = permissiveSocketFactory()
            hostnameVerifier = HostnameVerifier { _, _ -> true }
        }
        return try {
            connection.connect()
            val leaf = connection.serverCertificates.firstOrNull() as? X509Certificate
                ?: throw IOException("El portátil no presentó un certificado TLS.")
            sha256Hex(leaf.encoded)
        } catch (error: Exception) {
            throw IOException(
                "No se pudo leer el certificado del portátil. Revisa la dirección https:// y que ambos estén en la misma red.",
                error
            )
        } finally {
            connection.disconnect()
        }
    }

    fun pair(baseUrl: String, code: String, deviceId: String, pin: String): JSONObject {
        val body = JSONObject().apply {
            put("code", code)
            put("device_id", deviceId)
        }
        return post("$baseUrl/api/pair", body, token = null, pin = pin)
    }

    fun sync(baseUrl: String, token: String, request: JSONObject, pin: String): SyncReply {
        return postReply("$baseUrl/api/sync", request, token, pin)
    }

    /** Conditional poll: the host answers 304 when its ordered log has not changed. */
    fun syncPoll(
        baseUrl: String,
        token: String,
        cursor: String?,
        etag: String?,
        pin: String
    ): SyncPollResult {
        val query = cursor?.let { "?cursor=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        val connection = open("$baseUrl/api/sync$query", pin).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Astronium-Token", token)
            if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
        }
        return try {
            val status = connection.responseCode
            val nextEtag = connection.getHeaderField("ETag")
            if (status == 304) return SyncPollResult(true, null, nextEtag ?: etag)
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(text).optString("error") }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "El anfitrión respondió con HTTP $status."
                throw IOException(message)
            }
            SyncPollResult(false, JSONObject(text), nextEtag)
        } finally {
            connection.disconnect()
        }
    }

    fun uploadPhoto(baseUrl: String, token: String, hash: String, bytes: ByteArray, pin: String) {
        val connection = open("$baseUrl/api/photo/$hash", pin).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "image/jpeg")
            setRequestProperty("X-Astronium-Token", token)
        }
        try {
            connection.outputStream.use { it.write(bytes) }
            val status = connection.responseCode
            if (status !in 200..299) {
                throw IOException(errorMessage(connection, status))
            }
        } finally {
            connection.disconnect()
        }
    }

    fun downloadPhoto(baseUrl: String, token: String, hash: String, pin: String): ByteArray? {
        val connection = open("$baseUrl/api/photo/$hash", pin).apply {
            requestMethod = "GET"
            setRequestProperty("X-Astronium-Token", token)
        }
        return try {
            val status = connection.responseCode
            if (status == 404) return null
            if (status !in 200..299) throw IOException(errorMessage(connection, status))
            connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    private fun requireHttps(baseUrl: String) {
        if (!baseUrl.startsWith("https://", ignoreCase = true)) {
            throw IllegalArgumentException("La dirección debe empezar por https://.")
        }
    }

    private fun open(url: String, pin: String): HttpsURLConnection {
        requireHttps(url)
        val normalizedPin = normalizePin(pin)
        return (URL(url).openConnection() as HttpsURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 45_000
            sslSocketFactory = pinnedFactory(normalizedPin)
            hostnameVerifier = pinnedHostnameVerifier(normalizedPin)
        }
    }

    private fun pinnedFactory(pin: String): SSLSocketFactory =
        pinnedFactories.getOrPut(pin) {
            val context = SSLContext.getInstance("TLS")
            context.init(null, arrayOf<TrustManager>(PinnedTrustManager(pin)), SecureRandom())
            context.socketFactory
        }

    private fun permissiveSocketFactory(): SSLSocketFactory {
        val context = SSLContext.getInstance("TLS")
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        context.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        return context.socketFactory
    }

    private fun pinnedHostnameVerifier(pin: String): HostnameVerifier = HostnameVerifier { _, session ->
        val leaf = runCatching {
            session.peerCertificates.firstOrNull() as? X509Certificate
        }.getOrNull()
        leaf != null && MessageDigest.isEqual(
            sha256Hex(leaf.encoded).toByteArray(Charsets.US_ASCII),
            pin.toByteArray(Charsets.US_ASCII)
        )
    }

    private class PinnedTrustManager(private val pin: String) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("Este cliente no acepta certificados de servidor entrantes.")
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val leaf = chain?.firstOrNull() ?: throw CertificateException("El portátil no presentó certificado TLS.")
            val actual = sha256Hex(leaf.encoded).toByteArray(Charsets.US_ASCII)
            if (!MessageDigest.isEqual(actual, pin.toByteArray(Charsets.US_ASCII))) {
                throw CertificateException("El certificado TLS del portátil cambió. Vuelve a vincular con el código de seguridad actual.")
            }
            leaf.checkValidity()
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun errorMessage(connection: HttpsURLConnection, status: Int): String {
        val text = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        return runCatching { JSONObject(text).optString("error") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "El anfitrión respondió con HTTP $status."
    }

    private fun post(url: String, body: JSONObject, token: String?, pin: String): JSONObject =
        postReply(url, body, token, pin).body

    private fun postReply(url: String, body: JSONObject, token: String?, pin: String): SyncReply {
        val connection = open(url, pin).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            if (token != null) setRequestProperty("X-Astronium-Token", token)
        }
        return try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(text).optString("error") }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "El anfitrión respondió con HTTP $status."
                throw IOException(message)
            }
            SyncReply(JSONObject(text), connection.getHeaderField("ETag"))
        } finally {
            connection.disconnect()
        }
    }
}
