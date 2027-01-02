package app.astronium.mobile

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.Habit
import app.astronium.mobile.core.isComplete
import app.astronium.mobile.core.valueOn
import app.astronium.mobile.data.AstroniumRepository
import app.astronium.mobile.data.AppUpdater
import app.astronium.mobile.data.BackupBundle
import app.astronium.mobile.data.BackupCodec
import app.astronium.mobile.data.BackupCrypto
import app.astronium.mobile.data.BackupManager
import app.astronium.mobile.data.ImportCounts
import app.astronium.mobile.data.MAX_DIARY_PHOTOS
import app.astronium.mobile.data.Operation
import app.astronium.mobile.data.PhotoStore
import app.astronium.mobile.data.Reminder
import app.astronium.mobile.data.ReminderNotifications
import app.astronium.mobile.data.ReminderScheduler
import app.astronium.mobile.data.ReminderStore
import app.astronium.mobile.data.SyncApi
import app.astronium.mobile.ui.theme.AstroThemeChoice
import app.astronium.mobile.ui.theme.applyAstroniumTheme
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate

data class SyncUiState(
    val baseUrl: String = "",
    val paired: Boolean = false,
    val securityCode: String? = null,
    val busy: Boolean = false,
    val status: String? = null,
    val error: String? = null,
    val pending: Int = 0,
    val lastSyncedAt: Long? = null
)

data class BackupUiState(
    val folderUri: String? = null,
    val folderLabel: String = "Sin carpeta elegida",
    val enabled: Boolean = false,
    val frequencyHours: Int = 24,
    val retention: Int = 7,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val lastBackupAt: Long? = null
)

data class UpdateUiState(
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val available: AppUpdater.Release? = null,
    val apkPath: String? = null,
    val message: String? = null,
    val error: String? = null
)

/** Último registro del día que se puede revertir sin perder el valor anterior. */
data class LogUndo(
    val habitId: Long,
    val day: LocalDate,
    val previousValue: Double?,
    val habitName: String
)

/**
 * First vertical slice state holder. Database calls are tiny SQLite operations on the
 * main thread for now; the repository boundary is ready to move behind a ViewModel/IO
 * dispatcher when sync and larger histories arrive.
 */
class AppController(context: Context, seedDemo: Boolean) {
    private val appContext = context.applicationContext
    private val repository = AstroniumRepository(context.applicationContext)
    private val prefs = context.applicationContext.getSharedPreferences("astronium_sync", Context.MODE_PRIVATE)
    private val backupManager = BackupManager(context.applicationContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    var state by mutableStateOf(AppState(today = LocalDate.now()))
        private set
    var syncState by mutableStateOf(SyncUiState())
        private set
    var backupState by mutableStateOf(BackupUiState())
        private set
    var updateState by mutableStateOf(UpdateUiState())
        private set
    var photoError by mutableStateOf<String?>(null)
        private set
    var reminders by mutableStateOf<List<Reminder>>(emptyList())
        private set
    var themeChoice by mutableStateOf(AstroThemeChoice.SELVA)
        private set
    var reduceMotion by mutableStateOf(false)
        private set
    var lastLogUndo by mutableStateOf<LogUndo?>(null)
        private set
    val darkTheme: Boolean get() = themeChoice.isDark
    private var autoBackupRunning = false

    init {
        val uiPrefs = appContext.getSharedPreferences("astronium_ui", Context.MODE_PRIVATE)
        val savedTheme = uiPrefs.getString("theme_choice", null)
        themeChoice = AstroThemeChoice.entries.firstOrNull { it.name == savedTheme }
            ?: if (uiPrefs.getBoolean("dark_theme", false)) AstroThemeChoice.NOCHE else AstroThemeChoice.SELVA
        reduceMotion = uiPrefs.getBoolean("reduce_motion", false)
        applyAstroniumTheme(themeChoice)
        if (seedDemo) repository.ensureDemoData(LocalDate.now())
        repository.ensureJournalBaseline(LocalDate.now())
        ReminderNotifications.ensureChannel(appContext)
        loadBackupState()
        loadSyncPrefs()
        loadReminders()
        refresh()
    }

    private fun refresh(today: LocalDate = LocalDate.now()) {
        state = repository.loadState(today)
        syncState = syncState.copy(pending = repository.outboxCount())
        maybeAutoBackup()
    }

    fun toggleHabit(habit: Habit) {
        val previous = state.valueOn(habit.id, state.today)
        val done = habit.isComplete(previous)
        if (habit.isNumeric) {
            repository.addStep(habit, state.today)
        } else {
            repository.setCheck(habit.id, state.today, !done)
        }
        lastLogUndo = LogUndo(habit.id, state.today, previous, habit.name)
        refresh()
    }

    fun undoLastLog() {
        val undo = lastLogUndo ?: return
        if (state.habits.none { it.id == undo.habitId }) {
            lastLogUndo = null
            return
        }
        repository.setLogValue(undo.habitId, undo.day, undo.previousValue)
        lastLogUndo = null
        refresh()
    }

    fun saveLogNote(habitId: Long, day: LocalDate, note: String?) {
        repository.setLogNote(habitId, day, note)
        refresh()
    }

    fun saveLogDetails(habitId: Long, day: LocalDate, note: String?, timeMinutes: Int?, tags: List<String>) {
        repository.setLogDetails(habitId, day, note, timeMinutes, tags)
        refresh()
    }

    fun addHabit(
        name: String,
        entryMode: EntryMode,
        unit: String,
        target: Double?,
        step: Double,
        iconKey: String,
        colorKey: String,
        scheduleMask: Int = 0,
        weeklyTarget: Int = 0,
        goalDirection: GoalDirection = GoalDirection.AT_LEAST
    ) {
        repository.addHabit(name, entryMode, unit, target, step, iconKey, colorKey, goalDirection, scheduleMask, weeklyTarget)
        refresh()
    }

    fun updateHabit(
        habitId: Long,
        name: String,
        entryMode: EntryMode,
        unit: String,
        target: Double?,
        step: Double,
        iconKey: String,
        colorKey: String,
        scheduleMask: Int = 0,
        weeklyTarget: Int = 0,
        goalDirection: GoalDirection = GoalDirection.AT_LEAST
    ) {
        repository.updateHabit(habitId, name, entryMode, unit, target, step, iconKey, colorKey, goalDirection)
        repository.setHabitScheduleMask(habitId, scheduleMask)
        repository.setHabitWeeklyTarget(habitId, weeklyTarget)
        refresh()
    }

    fun setHabitArchived(habitId: Long, archived: Boolean) {
        repository.setHabitArchived(habitId, archived)
        refresh()
    }

    fun setHabitPaused(habitId: Long, paused: Boolean) {
        repository.setHabitPaused(habitId, paused)
        refresh()
    }

    fun moveHabit(habitId: Long, delta: Int) {
        repository.moveHabit(habitId, delta)
        refresh()
    }

    fun deleteHabit(habitId: Long) {
        repository.deleteHabit(habitId)
        reminders.filter { it.habitId == habitId }.forEach { reminder ->
            ReminderScheduler.cancel(appContext, reminder)
            ReminderStore.remove(appContext, reminder.id)
        }
        loadReminders()
        refresh()
    }

    fun saveDiary(day: LocalDate, body: String, tags: List<String>) {
        repository.saveDiary(day, body, tags)
        refresh()
    }

    fun resetDemo() {
        reminders.forEach { ReminderScheduler.cancel(appContext, it) }
        ReminderStore.clear(appContext)
        loadReminders()
        repository.resetDemo(state.today)
        refresh()
    }

    fun addReminder(habitId: Long, hour: Int, minute: Int) {
        val reminder = ReminderStore.add(appContext, habitId, hour, minute)
        ReminderScheduler.schedule(appContext, reminder)
        loadReminders()
    }

    fun removeReminder(reminderId: Int) {
        reminders.firstOrNull { it.id == reminderId }?.let {
            ReminderScheduler.cancel(appContext, it)
        }
        ReminderStore.remove(appContext, reminderId)
        loadReminders()
    }

    private fun loadReminders() {
        reminders = ReminderStore.all(appContext)
    }

    fun exportBackupJson(password: String? = null): String {
        val json = repository.exportBackupJson()
        return if (password.isNullOrEmpty()) json else BackupCrypto.encrypt(json, password)
    }

    fun exportBackupCsvZip(): ByteArray = BackupCodec.csvZip(repository.exportBackupBundle())

    fun parseBackupText(text: String, password: String? = null): BackupBundle {
        if (BackupCrypto.isEncrypted(text)) {
            if (password.isNullOrEmpty()) {
                throw IllegalArgumentException("Esta copia está cifrada. Escribe su contraseña para abrirla.")
            }
            return BackupCodec.parse(BackupCrypto.decrypt(text, password))
        }
        return BackupCodec.parse(text)
    }

    fun importBackup(bundle: BackupBundle): ImportCounts {
        val counts = repository.importBackupReplace(bundle)
        refresh()
        return counts
    }

    fun attachPhoto(day: LocalDate, uri: Uri) {
        photoError = null
        try {
            if ((state.diary[day]?.photos?.size ?: 0) >= MAX_DIARY_PHOTOS) {
                photoError = "Una página puede llevar hasta tres fotos. Quita una para añadir otra."
                return
            }
            val hash = PhotoStore.importFromUri(appContext, uri)
            repository.addDiaryPhoto(day, hash)
            refresh()
        } catch (error: Exception) {
            photoError = error.message ?: "No se pudo añadir la foto."
        }
    }

    fun removePhoto(day: LocalDate, hash: String) {
        repository.removeDiaryPhoto(day, hash)
        refresh()
    }

    fun clearPhotoError() {
        photoError = null
    }

    fun setDarkThemeEnabled(enabled: Boolean) {
        selectTheme(if (enabled) AstroThemeChoice.NOCHE else AstroThemeChoice.SELVA)
    }

    fun selectTheme(theme: AstroThemeChoice) {
        themeChoice = theme
        appContext.getSharedPreferences("astronium_ui", Context.MODE_PRIVATE)
            .edit()
            .putString("theme_choice", theme.name)
            .putBoolean("dark_theme", theme.isDark)
            .apply()
        applyAstroniumTheme(theme)
    }

    fun changeReduceMotion(enabled: Boolean) {
        reduceMotion = enabled
        appContext.getSharedPreferences("astronium_ui", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("reduce_motion", enabled)
            .apply()
    }

    fun checkForUpdates() {
        if (updateState.checking || updateState.downloading) return
        updateState = UpdateUiState(checking = true)
        Thread {
            runCatching { AppUpdater.latestRelease() }.fold(
                onSuccess = { release ->
                    val newer = AppUpdater.isNewer(release.version, BuildConfig.VERSION_NAME)
                    mainHandler.post {
                        updateState = if (newer) {
                            UpdateUiState(
                                available = release,
                                message = "Nueva versión disponible: ${release.version}."
                            )
                        } else {
                            UpdateUiState(
                                message = "Ya tienes la última versión (${BuildConfig.VERSION_NAME})."
                            )
                        }
                    }
                },
                onFailure = {
                    mainHandler.post {
                        updateState = UpdateUiState(
                            error = "No se pudo comprobar la actualización. Revisa tu conexión e inténtalo de nuevo."
                        )
                    }
                }
            )
        }.start()
    }

    fun downloadUpdate() {
        val release = updateState.available ?: return
        if (updateState.downloading || updateState.checking) return
        updateState = updateState.copy(downloading = true, error = null, message = "Descargando y verificando el APK…")
        Thread {
            runCatching { AppUpdater.downloadVerified(appContext, release) }.fold(
                onSuccess = { file ->
                    mainHandler.post {
                        updateState = updateState.copy(
                            downloading = false,
                            apkPath = file.absolutePath,
                            message = "Actualización ${release.version} descargada y verificada."
                        )
                    }
                },
                onFailure = {
                    mainHandler.post {
                        updateState = updateState.copy(
                            downloading = false,
                            error = "No se pudo descargar el APK oficial. Revisa tu conexión e inténtalo de nuevo."
                        )
                    }
                }
            )
        }.start()
    }

    fun installUpdate() {
        val file = updateState.apkPath?.let { File(it) } ?: return
        if (!file.isFile) {
            updateState = updateState.copy(apkPath = null, error = "El APK descargado ya no está disponible.")
            return
        }
        if (!AppUpdater.canInstallPackages(appContext)) {
            AppUpdater.requestInstallPermission(appContext)
            updateState = updateState.copy(
                error = "Permite instalar aplicaciones desconocidas desde Astronium y vuelve a pulsar «Instalar actualización»."
            )
            return
        }
        runCatching { AppUpdater.installApk(appContext, file) }.onFailure {
            updateState = updateState.copy(error = "No se pudo abrir el instalador de Android.")
        }
    }

    fun chooseBackupFolder(uri: Uri) {
        backupManager.chooseFolder(uri)
        loadBackupState()
        maybeAutoBackup()
    }

    fun setBackupEnabled(enabled: Boolean) {
        backupManager.setEnabled(enabled)
        loadBackupState()
        maybeAutoBackup()
    }

    fun setBackupFrequency(hours: Int) {
        backupManager.setFrequencyHours(hours)
        loadBackupState()
    }

    fun setBackupRetention(count: Int) {
        backupManager.setRetention(count)
        loadBackupState()
    }

    fun backupNow() {
        if (backupState.busy) return
        if (backupManager.folderUri() == null) {
            backupState = backupState.copy(error = "Elige una carpeta para las copias.")
            return
        }
        backupState = backupState.copy(busy = true, message = "Creando copia…", error = null)
        Thread {
            try {
                val json = repository.exportBackupJson()
                val name = backupManager.writeSnapshot(json)
                val now = System.currentTimeMillis()
                backupManager.markSuccess(now, "Copia guardada: $name")
                mainHandler.post {
                    backupState = backupState.copy(busy = false)
                    loadBackupState()
                    autoBackupRunning = false
                }
            } catch (error: Exception) {
                backupManager.markError(error.message ?: "No se pudo crear la copia.")
                mainHandler.post {
                    backupState = backupState.copy(busy = false)
                    loadBackupState()
                }
            }
        }.start()
    }

    private fun loadBackupState() {
        backupState = BackupUiState(
            folderUri = backupManager.folderUri(),
            folderLabel = backupManager.folderLabel(),
            enabled = backupManager.isEnabled(),
            frequencyHours = backupManager.frequencyHours(),
            retention = backupManager.retention(),
            busy = backupState.busy,
            message = backupManager.lastMessage(),
            error = backupManager.lastError(),
            lastBackupAt = backupManager.lastBackupAt()
        )
    }

    private fun maybeAutoBackup() {
        if (autoBackupRunning || backupState.busy) return
        if (!backupManager.dueForAuto()) return
        if (backupManager.folderUri() == null) {
            backupState = backupState.copy(enabled = true, error = "Elige una carpeta para las copias automáticas.")
            return
        }
        autoBackupRunning = true
        backupState = backupState.copy(busy = true, error = null)
        Thread {
            try {
                val json = repository.exportBackupJson()
                val name = backupManager.writeSnapshot(json)
                val now = System.currentTimeMillis()
                backupManager.markSuccess(now, "Copia automática guardada: $name")
                mainHandler.post {
                    autoBackupRunning = false
                    backupState = backupState.copy(busy = false)
                    loadBackupState()
                }
            } catch (error: Exception) {
                backupManager.markError(error.message ?: "No se pudo crear la copia automática.")
                mainHandler.post {
                    autoBackupRunning = false
                    backupState = backupState.copy(busy = false)
                    loadBackupState()
                }
            }
        }.start()
    }

    fun syncNow() {
        if (syncState.busy) return
        val base = prefs.getString("base_url", null)
        val token = prefs.getString("token", null)
        val pin = prefs.getString("tls_pin", null)
        if (base.isNullOrBlank() || token.isNullOrBlank() || pin.isNullOrBlank()) {
            syncState = syncState.copy(error = "Primero vincula este Android con el portátil.")
            return
        }
        runSyncInBackground(base, token, pin)
    }

    fun pairWithHost(rawUrl: String, code: String, securityCode: String) {
        if (syncState.busy) return
        val base = try {
            SyncApi.normalizeBase(rawUrl)
        } catch (error: Exception) {
            syncState = syncState.copy(error = error.message ?: "Dirección inválida.")
            return
        }
        if (!Regex("\\d{6}").matches(code.trim())) {
            syncState = syncState.copy(error = "El código de emparejamiento tiene 6 dígitos.")
            return
        }
        val expectedCode = try {
            SyncApi.normalizeSecurityCode(securityCode)
        } catch (error: Exception) {
            syncState = syncState.copy(error = error.message ?: "Código de seguridad TLS inválido.")
            return
        }
        syncState = syncState.copy(busy = true, status = "Comprobando certificado TLS…", error = null)
        Thread {
            var paired = false
            try {
                val pin = SyncApi.probeFingerprint(base)
                if (SyncApi.securityCode(pin) != expectedCode) {
                    throw IOException(
                        "El código de seguridad TLS no coincide. Revisa la dirección y copia otra vez el código que muestra el portátil."
                    )
                }
                val pair = SyncApi.pair(base, code.trim(), repository.deviceId(), pin)
                val token = pair.getString("token")
                prefs.edit()
                    .putString("base_url", base)
                    .putString("token", token)
                    .putString("server_id", pair.optString("server_id"))
                    .putString("tls_pin", pin)
                    .remove("sync_etag")
                    .remove("sync_cursor")
                    .apply()
                paired = true
                val received = executeFullSync(base, token, pin)
                val now = System.currentTimeMillis()
                prefs.edit().putLong("last_sync_at", now).apply()
                mainHandler.post {
                    syncState = SyncUiState(
                        baseUrl = base,
                        paired = true,
                        securityCode = expectedCode,
                        busy = false,
                        status = "Al día · $received operaciones",
                        error = null,
                        pending = repository.outboxCount(),
                        lastSyncedAt = now
                    )
                    refresh()
                }
            } catch (error: Exception) {
                val message = error.message ?: "No se pudo completar la sincronización."
                mainHandler.post {
                    syncState = if (paired) {
                        syncState.copy(
                            baseUrl = base,
                            paired = true,
                            securityCode = expectedCode,
                            busy = false,
                            status = null,
                            error = "Emparejado, pero falló la primera sincronización: $message"
                        )
                    } else {
                        syncState.copy(busy = false, status = null, error = message)
                    }
                }
            }
        }.start()
    }

    fun forgetHost() {
        prefs.edit()
            .remove("base_url").remove("token").remove("server_id")
            .remove("last_sync_at").remove("tls_pin")
            .remove("sync_etag").remove("sync_cursor").apply()
        syncState = SyncUiState(pending = repository.outboxCount())
    }

    private fun loadSyncPrefs() {
        var base = prefs.getString("base_url", null).orEmpty()
        if (base.startsWith("http://", ignoreCase = true)) {
            // La versión anterior hablaba HTTP en claro. El enlace debe repetirse para
            // confirmar el código del certificado nuevo antes de enviar el token.
            base = "https://" + base.substring("http://".length)
            prefs.edit()
                .putString("base_url", base)
                .remove("token").remove("server_id").remove("tls_pin").remove("last_sync_at")
                .remove("sync_etag").remove("sync_cursor")
                .apply()
        }
        val pin = prefs.getString("tls_pin", null).takeIf { !it.isNullOrBlank() }
        val paired = pin != null && !prefs.getString("token", null).isNullOrBlank()
        val last = prefs.getLong("last_sync_at", 0L).takeIf { it > 0L }
        syncState = SyncUiState(
            baseUrl = base,
            paired = paired,
            securityCode = pin?.let { runCatching { SyncApi.securityCode(it) }.getOrNull() },
            pending = repository.outboxCount(),
            lastSyncedAt = last
        )
    }

    private fun runSyncInBackground(baseUrl: String, token: String, pin: String) {
        if (syncState.busy) return
        syncState = syncState.copy(busy = true, status = "Sincronizando…", error = null)
        Thread {
            try {
                val received = executeFullSync(baseUrl, token, pin)
                val now = System.currentTimeMillis()
                prefs.edit().putLong("last_sync_at", now).apply()
                mainHandler.post {
                    syncState = syncState.copy(
                        baseUrl = baseUrl,
                        paired = true,
                        busy = false,
                        status = "Al día · $received operaciones",
                        error = null,
                        lastSyncedAt = now
                    )
                    refresh()
                }
            } catch (error: Exception) {
                val message = error.message ?: "No se pudo sincronizar."
                mainHandler.post {
                    syncState = syncState.copy(busy = false, status = null, error = message)
                }
            }
        }.start()
    }

    /**
     * Sends the complete outbox, then rebuilds local data from the host's ordered operation
     * log. Sending a null cursor makes the host return its whole log, which avoids ordering
     * drift when this device has edits from an offline session.
     */
    private fun executeFullSync(baseUrl: String, token: String, pin: String): Int {
        uploadLocalPhotos(baseUrl, token, pin)
        val pending = repository.outboxOperations()
        val oldCursor = prefs.getString("sync_cursor", null)
        val oldEtag = prefs.getString("sync_etag", null)
        val response: JSONObject
        val etag: String?
        val rebuild: Boolean
        if (pending.isEmpty()) {
            val poll = SyncApi.syncPoll(baseUrl, token, oldCursor, oldEtag, pin)
            if (poll.notModified) {
                downloadMissingPhotos(baseUrl, token, pin)
                return 0
            }
            response = poll.body ?: throw IOException("El anfitrión devolvió una respuesta vacía.")
            etag = poll.etag
            rebuild = oldCursor == null || response.optBoolean("full_snapshot_required", false)
        } else {
            val request = JSONObject().apply {
                put("v", 1)
                put("type", "request")
                put("device_id", repository.deviceId())
                put("cursor", JSONObject.NULL)
                put("operations", JSONArray().apply { pending.forEach { put(it.toJson()) } })
            }
            val reply = SyncApi.sync(baseUrl, token, request, pin)
            response = reply.body
            etag = reply.etag
            rebuild = true
        }
        if (response.optInt("v") != 1 || response.optString("type") != "response") {
            throw IOException("Respuesta inesperada del anfitrión.")
        }
        if (pending.isNotEmpty()) {
            val ack = response.optJSONArray("ack") ?: JSONArray()
            val ackIds = (0 until ack.length()).map { ack.optString(it) }.toSet()
            val missing = pending.count { it.opId !in ackIds }
            if (missing > 0) {
                throw IOException("El anfitrión no confirmó $missing operaciones; no se modificaron los datos locales.")
            }
        }
        val returned = response.getJSONArray("operations")
        val operations = ArrayList<Operation>(returned.length())
        for (index in 0 until returned.length()) {
            operations += Operation.fromJson(returned.getJSONObject(index))
        }
        if (rebuild) {
            repository.rebuildFromServerOperations(operations)
        } else {
            operations.forEach { repository.applyRemoteOperation(it) }
        }
        downloadMissingPhotos(baseUrl, token, pin)
        val saved = prefs.edit().putString("sync_cursor", response.getString("cursor"))
        if (!etag.isNullOrBlank()) saved.putString("sync_etag", etag)
        saved.apply()
        return operations.size
    }

    private fun uploadLocalPhotos(baseUrl: String, token: String, pin: String) {
        val ids = repository.loadState().diary.values.flatMap { it.photos }.distinct()
        for (hash in ids) {
            val file = PhotoStore.photoFile(appContext, hash)
            if (file.exists()) {
                SyncApi.uploadPhoto(baseUrl, token, hash, file.readBytes(), pin)
            }
        }
    }

    private fun downloadMissingPhotos(baseUrl: String, token: String, pin: String) {
        val ids = repository.loadState().diary.values.flatMap { it.photos }.distinct()
        for (hash in ids) {
            if (!PhotoStore.exists(appContext, hash)) {
                val bytes = SyncApi.downloadPhoto(baseUrl, token, hash, pin)
                    ?: throw IOException("El anfitrión no tiene la foto $hash.")
                PhotoStore.saveBytes(appContext, hash, bytes)
            }
        }
    }
}
