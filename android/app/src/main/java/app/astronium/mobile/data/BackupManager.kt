package app.astronium.mobile.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Automatic JSON snapshots into a user-chosen Storage Access Framework tree.
 * The tree permission is persisted with the app preferences.
 */
class BackupManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("astronium_backup", Context.MODE_PRIVATE)

    fun folderUri(): String? = prefs.getString("folder_uri", null)?.takeIf { it.isNotBlank() }

    fun folderLabel(): String =
        prefs.getString("folder_label", null)?.takeIf { it.isNotBlank() } ?: "Sin carpeta elegida"

    fun isEnabled(): Boolean = prefs.getBoolean("enabled", false)

    fun frequencyHours(): Int = prefs.getInt("frequency_hours", 24).let { if (it > 0) it else 24 }

    fun retention(): Int = prefs.getInt("retention", 7).coerceIn(1, 100)

    fun lastBackupAt(): Long? = prefs.getLong("last_backup_at", 0L).takeIf { it > 0L }

    fun lastMessage(): String? = prefs.getString("last_message", null)

    fun lastError(): String? = prefs.getString("last_error", null)

    fun chooseFolder(uri: Uri) {
        try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some document providers only grant read/permission for the current launch.
        }
        val dir = DocumentFile.fromTreeUri(appContext, uri)
        val label = dir?.name ?: uri.lastPathSegment ?: "Carpeta elegida"
        prefs.edit()
            .putString("folder_uri", uri.toString())
            .putString("folder_label", label)
            .apply()
    }

    fun setEnabled(value: Boolean) {
        prefs.edit().putBoolean("enabled", value).apply()
    }

    fun setFrequencyHours(hours: Int) {
        prefs.edit().putInt("frequency_hours", hours).apply()
    }

    fun setRetention(count: Int) {
        prefs.edit().putInt("retention", count).apply()
    }

    fun dueForAuto(now: Long = System.currentTimeMillis()): Boolean {
        if (!isEnabled()) return false
        val last = lastBackupAt() ?: return true
        return now - last >= frequencyHours() * 3600_000L
    }

    fun markSuccess(time: Long = System.currentTimeMillis(), message: String) {
        prefs.edit()
            .putLong("last_backup_at", time)
            .putString("last_message", message)
            .remove("last_error")
            .apply()
    }

    fun markError(message: String) {
        prefs.edit()
            .putString("last_error", message)
            .remove("last_message")
            .apply()
    }

    fun writeSnapshot(json: String): String {
        val uriText = folderUri() ?: error("Elige una carpeta para las copias.")
        val dir = DocumentFile.fromTreeUri(appContext, Uri.parse(uriText))
            ?: error("La carpeta elegida ya no está disponible.")
        if (!dir.exists() || !dir.isDirectory) {
            error("La carpeta elegida ya no está disponible o no es una carpeta.")
        }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val name = "astronium-backup-$stamp.json"
        val file = dir.findFile(name) ?: dir.createFile("application/json", name)
            ?: error("No se pudo crear el archivo en la carpeta elegida.")
        appContext.contentResolver.openOutputStream(file.uri, "wt")?.use {
            it.write(json.toByteArray(Charsets.UTF_8))
        } ?: error("No se pudo escribir en la carpeta elegida.")

        val backups = dir.listFiles()
            .filter {
                it.isFile &&
                    it.name?.startsWith("astronium-backup-") == true &&
                    it.name?.endsWith(".json") == true
            }
            .sortedBy { it.name }
        val keep = retention()
        if (backups.size > keep) {
            backups.take(backups.size - keep).forEach { old -> old.delete() }
        }
        return name
    }
}
