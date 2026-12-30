package app.astronium.mobile.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Comprueba las releases públicas de Astronium y descarga el APK oficial.
 * La descarga se verifica con el SHA-256 que publica GitHub antes de ofrecerla.
 */
object AppUpdater {
    private const val LATEST_RELEASE =
        "https://api.github.com/repos/eddydktslorp/Astronium/releases/latest"
    private const val USER_AGENT = "Astronium-Updater/1.1"

    data class Release(
        val version: String,
        val apkUrl: String,
        val sha256: String?,
        val pageUrl: String
    )

    fun parseRelease(json: String): Release? {
        val root = JSONObject(json)
        val version = root.optString("tag_name").trim().removePrefix("v").removePrefix("V")
        if (version.isBlank()) return null
        val assets = root.optJSONArray("assets") ?: return null
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val url = asset.optString("browser_download_url")
            if (!url.startsWith("https://")) continue
            val digest = asset.optString("digest").removePrefix("sha256:").takeIf {
                it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
            }
            val page = root.optString("html_url")
            return Release(
                version = version,
                apkUrl = url,
                sha256 = digest,
                pageUrl = page.takeIf { it.startsWith("https://") } ?: "https://github.com/eddydktslorp/Astronium/releases"
            )
        }
        return null
    }

    fun isNewer(candidate: String, current: String): Boolean {
        val left = versionParts(candidate)
        val right = versionParts(current)
        for (index in 0 until maxOf(left.size, right.size)) {
            val a = left.getOrElse(index) { 0 }
            val b = right.getOrElse(index) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun versionParts(value: String): List<Int> =
        value.trim().removePrefix("v").removePrefix("V").substringBefore('-')
            .split('.').map { it.toIntOrNull() ?: 0 }

    fun latestRelease(): Release {
        val connection = (URL(LATEST_RELEASE).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 20_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode != 200) {
                throw IOException("GitHub respondió ${connection.responseCode}.")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseRelease(body) ?: throw IOException("La última release no contiene un APK.")
        } finally {
            connection.disconnect()
        }
    }

    fun downloadVerified(context: Context, release: Release): File {
        val folder = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(folder, "astronium-${release.version}-android.apk")
        if (target.isFile && (release.sha256 == null || sha256(target) == release.sha256.lowercase())) {
            return target
        }
        val temporary = File(folder, "${target.name}.part")
        if (temporary.exists()) temporary.delete()
        val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("No se pudo descargar el APK (${connection.responseCode}).")
            }
            connection.inputStream.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            }
            if (release.sha256 != null && sha256(temporary) != release.sha256.lowercase()) {
                temporary.delete()
                throw IOException("El APK descargado no coincide con el SHA-256 oficial.")
            }
            if (target.exists() && !target.delete()) throw IOException("No se pudo reemplazar el APK anterior.")
            if (!temporary.renameTo(target)) throw IOException("No se pudo guardar el APK descargado.")
            return target
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun canInstallPackages(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun requestInstallPermission(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun installApk(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
