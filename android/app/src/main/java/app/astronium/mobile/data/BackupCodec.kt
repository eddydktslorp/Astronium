package app.astronium.mobile.data

import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.HabitChange
import app.astronium.mobile.core.tagsOn
import app.astronium.mobile.core.timeOn
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class BackupHabit(
    val id: String,
    val name: String,
    val entryMode: EntryMode,
    val unit: String,
    val target: Double?,
    val step: Double,
    val iconKey: String,
    val colorKey: String,
    val position: Int,
    val archived: Boolean,
    val paused: Boolean = false,
    val scheduleMask: Int = 0,
    val weeklyTarget: Int = 0,
    val goalDirection: GoalDirection = GoalDirection.AT_LEAST,
    val history: List<HabitChange> = emptyList()
)

data class BackupLog(
    val habitId: String,
    val date: LocalDate,
    val value: Double,
    val note: String? = null,
    val timeMinutes: Int? = null,
    val tags: List<String> = emptyList()
)

data class BackupDiary(
    val date: LocalDate,
    val body: String,
    val tags: List<String>,
    val photoIds: List<String> = emptyList()
)

data class BackupPhoto(
    val hash: String,
    val mime: String = "image/jpeg",
    val data: String
)

data class BackupBundle(
    val exportedAt: String,
    val habits: List<BackupHabit>,
    val logs: List<BackupLog>,
    val diary: List<BackupDiary>,
    val photos: List<BackupPhoto> = emptyList()
)

data class ImportCounts(
    val habits: Int,
    val logs: Int,
    val diary: Int,
    val photos: Int = 0
)

/**
 * Portable backup JSON, compatible byte-for-byte in structure with the Rust
 * `astronium_protocol::BackupBundle`. Keep the field names in sync with
 * `protocol/v1/backup.schema.json`.
 */
object BackupCodec {
    const val FORMAT = "astronium-backup"
    const val VERSION = 1

    fun fromState(state: AppState): BackupBundle {
        val habits = state.habits.sortedWith(compareBy({ it.position }, { it.id }))
        val uuidByLocalId = habits.associate { it.id to it.uuid }
        val logs = mutableListOf<BackupLog>()
        state.logs.forEach { (habitId, entries) ->
            val uuid = uuidByLocalId[habitId] ?: return@forEach
            entries.forEach { (day, value) ->
                logs += BackupLog(
                    uuid, day, value, state.logNotes[habitId]?.get(day),
                    state.timeOn(habitId, day), state.tagsOn(habitId, day)
                )
            }
        }
        logs.sortWith(compareBy({ it.habitId }, { it.date }))
        val diary = state.diary.values
            .sortedBy { it.date }
            .map { BackupDiary(it.date, it.body, it.tags, it.photos) }
        return BackupBundle(
            exportedAt = java.time.Instant.now().toString(),
            habits = habits.map {
                BackupHabit(
                    id = it.uuid,
                    name = it.name,
                    entryMode = it.entryMode,
                    unit = it.unit,
                    target = it.target,
                    step = it.step,
                    iconKey = it.iconKey,
                    colorKey = it.colorKey,
                    position = it.position,
                    archived = it.archived,
                    paused = it.paused,
                    scheduleMask = it.scheduleMask,
                    weeklyTarget = it.weeklyTarget,
                    goalDirection = it.goalDirection,
                    history = it.history
                )
            },
            logs = logs,
            diary = diary
        )
    }

    fun toJson(bundle: BackupBundle): String {
        val root = JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("exported_at", bundle.exportedAt)
            put("habits", JSONArray().apply {
                bundle.habits.forEach { habit ->
                    put(JSONObject().apply {
                        put("id", habit.id)
                        put("name", habit.name)
                        put("entry_mode", habit.entryMode.name)
                        put("unit", habit.unit)
                        put("target", habit.target ?: JSONObject.NULL)
                        put("step", habit.step)
                        put("icon_key", habit.iconKey)
                        put("color_key", habit.colorKey)
                        put("position", habit.position)
                        put("archived", habit.archived)
                        put("paused", habit.paused)
                        put("schedule_mask", habit.scheduleMask)
                        put("weekly_target", habit.weeklyTarget)
                        put("goal_direction", habit.goalDirection.wire())
                        if (habit.history.isNotEmpty()) put("history", habitHistoryToJson(habit.history))
                    })
                }
            })
            put("logs", JSONArray().apply {
                bundle.logs.forEach { log ->
                    put(JSONObject().apply {
                        put("habit_id", log.habitId)
                        put("date", log.date.toString())
                        put("value", log.value)
                        if (log.note != null) put("note", log.note)
                        if (log.timeMinutes != null) put("time_minutes", log.timeMinutes)
                        if (log.tags.isNotEmpty()) put("tags", JSONArray(log.tags))
                    })
                }
            })
            put("diary", JSONArray().apply {
                bundle.diary.forEach { entry ->
                    put(JSONObject().apply {
                        put("date", entry.date.toString())
                        put("body", entry.body)
                        put("tags", JSONArray(entry.tags))
                        put("photo_ids", JSONArray(entry.photoIds))
                    })
                }
            })
            put("photos", JSONArray().apply {
                bundle.photos.forEach { photo ->
                    put(JSONObject().apply {
                        put("hash", photo.hash)
                        put("mime", photo.mime)
                        put("data", photo.data)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun parse(text: String): BackupBundle {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw IllegalArgumentException("El archivo no es una copia válida de Astronium.")
        }
        if (root.optString("format") != FORMAT) {
            throw IllegalArgumentException("El archivo no es una copia de Astronium.")
        }
        if (root.optInt("version", -1) != VERSION) {
            throw IllegalArgumentException("La copia usa una versión que esta app todavía no entiende.")
        }
        val exportedAt = root.optString("exported_at")
        val habitsJson = root.optJSONArray("habits")
            ?: throw IllegalArgumentException("La copia no contiene la lista de hábitos.")
        val ids = mutableSetOf<String>()
        val habits = (0 until habitsJson.length()).map { index ->
            val item = habitsJson.getJSONObject(index)
            val id = item.optString("id")
            val name = item.optString("name").trim()
            if (id.isBlank() || !ids.add(id)) {
                throw IllegalArgumentException("La copia tiene hábitos sin id o con un id repetido.")
            }
            if (name.isBlank()) throw IllegalArgumentException("Hay un hábito sin nombre en la copia.")
            val mode = try {
                EntryMode.valueOf(item.getString("entry_mode"))
            } catch (_: Exception) {
                throw IllegalArgumentException("Tipo de hábito desconocido en la copia.")
            }
            val step = item.optDouble("step", 1.0)
            if (!step.isFinite() || step <= 0.0) {
                throw IllegalArgumentException("El paso de «$name» no es válido.")
            }
            val target = if (item.isNull("target")) null else item.optDouble("target")
            if (target != null && (!target.isFinite() || target <= 0.0)) {
                throw IllegalArgumentException("La meta de «$name» no es válida.")
            }
            BackupHabit(
                id = id,
                name = name,
                entryMode = mode,
                unit = item.optString("unit"),
                target = target,
                step = step,
                iconKey = item.optString("icon_key", "leaf"),
                colorKey = item.optString("color_key", "sage"),
                position = item.optInt("position"),
                archived = item.optBoolean("archived", false),
                paused = item.optBoolean("paused", false),
                scheduleMask = item.optInt("schedule_mask", 0).let { if (it == 0x7f) 0 else it and 0x7f },
                weeklyTarget = item.optInt("weekly_target", 0).coerceIn(0, 7),
                goalDirection = GoalDirection.fromWire(item.optString("goal_direction")),
                history = habitHistoryFromJson(item.optJSONArray("history"))
            )
        }
        val logsJson = root.optJSONArray("logs")
            ?: throw IllegalArgumentException("La copia no contiene la lista de registros.")
        val logs = (0 until logsJson.length()).map { index ->
            val item = logsJson.getJSONObject(index)
            val habitId = item.optString("habit_id")
            if (habitId !in ids) {
                throw IllegalArgumentException("Un registro apunta a un hábito que no está en la copia.")
            }
            val day = try {
                LocalDate.parse(item.getString("date"))
            } catch (_: Exception) {
                throw IllegalArgumentException("Fecha de registro inválida en la copia.")
            }
            val value = item.optDouble("value")
            if (!value.isFinite()) throw IllegalArgumentException("Valor de registro inválido en la copia.")
            val rawNote = if (item.isNull("note")) null else item.optString("note").trim()
            if (rawNote != null && rawNote.length > 280) {
                throw IllegalArgumentException("Una nota de registro supera los 280 caracteres.")
            }
            val minutes = if (item.has("time_minutes") && !item.isNull("time_minutes")) item.optInt("time_minutes", -1) else null
            if (minutes != null && minutes !in 0 until 24 * 60) {
                throw IllegalArgumentException("Hora de registro inválida en la copia.")
            }
            val tagsJson = item.optJSONArray("tags")
            val tags = if (tagsJson == null) emptyList() else cleanLogTags(
                (0 until tagsJson.length()).map { tagsJson.optString(it) }
            )
            BackupLog(habitId, day, value, rawNote?.takeIf { it.isNotEmpty() }, minutes, tags)
        }
        val diaryJson = root.optJSONArray("diary")
            ?: throw IllegalArgumentException("La copia no contiene la lista del diario.")
        val diary = (0 until diaryJson.length()).map { index ->
            val item = diaryJson.getJSONObject(index)
            val day = try {
                LocalDate.parse(item.getString("date"))
            } catch (_: Exception) {
                throw IllegalArgumentException("Fecha de diario inválida en la copia.")
            }
            val tagsJson = item.optJSONArray("tags") ?: JSONArray()
            val tags = (0 until tagsJson.length()).map { tagsJson.optString(it) }
            val photosJson = item.optJSONArray("photo_ids") ?: JSONArray()
            val photos = (0 until photosJson.length()).map { photosJson.optString(it) }
            BackupDiary(day, item.optString("body"), tags, photos)
        }
        val photosJson = root.optJSONArray("photos") ?: JSONArray()
        val seenPhotoHashes = mutableSetOf<String>()
        val photos = (0 until photosJson.length()).map { index ->
            val item = photosJson.getJSONObject(index)
            val hash = item.optString("hash")
            if (!hash.matches(Regex("[0-9a-f]{64}")) || !seenPhotoHashes.add(hash)) {
                throw IllegalArgumentException("La copia tiene fotos con hash inválido o repetido.")
            }
            val mime = item.optString("mime", "image/jpeg")
            if (mime != "image/jpeg") {
                throw IllegalArgumentException("La copia contiene un tipo de foto no admitido.")
            }
            val data = item.optString("data")
            val bytes = try {
                Base64.getDecoder().decode(data)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("Los datos de una foto no son base64 válido.")
            }
            if (PhotoStore.sha256(bytes) != hash) {
                throw IllegalArgumentException("El contenido de una foto no coincide con su hash.")
            }
            BackupPhoto(hash, mime, data)
        }
        return BackupBundle(exportedAt, habits, logs, diary, photos)
    }

    private fun csvEscape(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }

    fun csvTables(bundle: BackupBundle): List<Pair<String, String>> {
        val habits = buildString {
            append("uuid,name,entry_mode,unit,target,step,icon_key,color_key,position,archived,paused,schedule_mask,weekly_target,goal_direction\n")
            bundle.habits.forEach { h ->
                append(
                    listOf(
                        csvEscape(h.id),
                        csvEscape(h.name),
                        csvEscape(h.entryMode.name),
                        csvEscape(h.unit),
                        h.target?.toString().orEmpty(),
                        h.step.toString(),
                        csvEscape(h.iconKey),
                        csvEscape(h.colorKey),
                        h.position.toString(),
                        h.archived.toString(),
                        h.paused.toString(),
                        h.scheduleMask.toString(),
                        h.weeklyTarget.toString(),
                        h.goalDirection.wire()
                    ).joinToString(",")
                )
                append('\n')
            }
        }
        val logs = buildString {
            append("habit_id,date,value,note,time_minutes,tags\n")
            bundle.logs.forEach { log ->
                append(
                    listOf(
                        csvEscape(log.habitId),
                        csvEscape(log.date.toString()),
                        log.value.toString(),
                        csvEscape(log.note.orEmpty()),
                        log.timeMinutes?.toString().orEmpty(),
                        csvEscape(log.tags.joinToString("|"))
                    )
                        .joinToString(",")
                )
                append('\n')
            }
        }
        val diary = buildString {
            append("date,body,tags,photo_ids\n")
            bundle.diary.forEach { entry ->
                append(
                    listOf(
                        csvEscape(entry.date.toString()),
                        csvEscape(entry.body),
                        csvEscape(entry.tags.joinToString("|")),
                        csvEscape(entry.photoIds.joinToString("|"))
                    ).joinToString(",")
                )
                append('\n')
            }
        }
        return listOf("habitos" to habits, "registros" to logs, "diario" to diary)
    }

    fun csvZip(bundle: BackupBundle): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            csvTables(bundle).forEach { (name, body) ->
                zip.putNextEntry(ZipEntry("astronium-$name.csv"))
                zip.write(body.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    fun suggestedJsonName(): String {
        val stamp = java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        return "astronium-backup-$stamp.json"
    }

    fun suggestedEncryptedJsonName(): String {
        val stamp = java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        return "astronium-backup-$stamp-cifrada.json"
    }

    fun suggestedZipName(): String {
        val stamp = java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        return "astronium-csv-$stamp.zip"
    }
}
