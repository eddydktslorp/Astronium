package app.astronium.mobile.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.DiaryEntry
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.Habit
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.Base64

const val MAX_DIARY_PHOTOS = 3

class AstroniumRepository(context: Context) {
    private val appContext = context.applicationContext
    private val helper = AstroniumDatabase(appContext)

    fun loadState(today: LocalDate = LocalDate.now()): AppState {
        val db = helper.readableDatabase
        val habits = mutableListOf<Habit>()
        db.query("habits", null, null, null, null, null, "position ASC, id ASC").use { cursor ->
            while (cursor.moveToNext()) {
                habits += cursor.toHabit()
            }
        }

        val logs = mutableMapOf<Long, MutableMap<LocalDate, Double>>()
        val logNotes = mutableMapOf<Long, MutableMap<LocalDate, String>>()
        val logTimes = mutableMapOf<Long, MutableMap<LocalDate, Int>>()
        val logTags = mutableMapOf<Long, MutableMap<LocalDate, List<String>>>()
        db.query("habit_logs", null, null, null, null, null, "date ASC").use { cursor ->
            while (cursor.moveToNext()) {
                val habitId = cursor.getLong(cursor.getColumnIndexOrThrow("habit_id"))
                val day = LocalDate.parse(cursor.getString(cursor.getColumnIndexOrThrow("date")))
                val value = cursor.getDouble(cursor.getColumnIndexOrThrow("value"))
                logs.getOrPut(habitId) { mutableMapOf() }[day] = value
                val note = cursor.getString(cursor.getColumnIndexOrThrow("note"))
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                if (note != null) {
                    logNotes.getOrPut(habitId) { mutableMapOf() }[day] = note
                }
                if (!cursor.isNull(cursor.getColumnIndexOrThrow("time_minutes"))) {
                    val minutes = cursor.getInt(cursor.getColumnIndexOrThrow("time_minutes"))
                    if (minutes in 0 until 24 * 60) {
                        logTimes.getOrPut(habitId) { mutableMapOf() }[day] = minutes
                    }
                }
                val tags = cleanLogTags(
                    cursor.getString(cursor.getColumnIndexOrThrow("tags")).orEmpty()
                        .split('|')
                )
                if (tags.isNotEmpty()) {
                    logTags.getOrPut(habitId) { mutableMapOf() }[day] = tags
                }
            }
        }

        val diary = mutableMapOf<LocalDate, DiaryEntry>()
        db.query("diary_entries", null, null, null, null, null, "date ASC").use { cursor ->
            while (cursor.moveToNext()) {
                val day = LocalDate.parse(cursor.getString(cursor.getColumnIndexOrThrow("date")))
                val body = cursor.getString(cursor.getColumnIndexOrThrow("body"))
                val rawTags = cursor.getString(cursor.getColumnIndexOrThrow("tags"))
                val rawPhotos = cursor.getString(cursor.getColumnIndexOrThrow("photo_ids"))
                diary[day] = DiaryEntry(
                    date = day,
                    body = body,
                    tags = rawTags.split("|").map { it.trim() }.filter { it.isNotEmpty() },
                    photos = rawPhotos.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                )
            }
        }

        return AppState(
            habits = habits,
            logs = logs,
            logNotes = logNotes,
            logTimes = logTimes,
            logTags = logTags,
            diary = diary,
            today = today
        )
    }

    fun ensureDemoData(today: LocalDate = LocalDate.now()) {
        val db = helper.writableDatabase
        val seeded = db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf("demo_seeded")).use { it.moveToFirst() }
        val hasHabits = db.rawQuery("SELECT COUNT(*) FROM habits", null).use { it.moveToFirst() && it.getInt(0) > 0 }
        if (!seeded && !hasHabits) {
            db.beginTransaction()
            try {
                DemoSeeder.seed(db, today)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        ensureJournalBaseline(today)
    }

    fun resetDemo(today: LocalDate = LocalDate.now()) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("habit_logs", null, null)
            db.delete("habits", null, null)
            db.delete("diary_entries", null, null)
            db.delete("meta", null, null)
            db.delete("outbox", null, null)
            db.delete("sync_ops", null, null)
            db.delete("applied_ops", null, null)
            db.delete("entity_versions", null, null)
            DemoSeeder.seed(db, today)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        SyncJournal.enqueueBaseline(db, loadState(today))
    }

    /** Fija el valor diario de un hábito o lo borra con null. También sirve para deshacer. */
    fun setLogValue(habitId: Long, day: LocalDate, value: Double?) {
        val db = helper.writableDatabase
        val uuid = requireNotNull(habitUuid(db, habitId)) { "No existe el hábito local $habitId" }
        if (value == null) clearValue(habitId, day) else setValue(habitId, day, value)
        SyncJournal.recordLocal(
            db,
            "log.set",
            JSONObject().apply {
                put("habit_id", uuid)
                put("date", day.toString())
                put("value", value ?: JSONObject.NULL)
            }
        )
    }

    /** Guarda o quita la nota de un registro existente. */
    fun setLogNote(habitId: Long, day: LocalDate, note: String?) {
        val db = helper.writableDatabase
        val value = currentValue(habitId, day) ?: return
        val (time, tags) = db.rawQuery(
            "SELECT time_minutes, tags FROM habit_logs WHERE habit_id = ? AND date = ?",
            arrayOf(habitId.toString(), day.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                val minutes = if (cursor.isNull(0)) null else cursor.getInt(0)
                minutes to cleanLogTags(cursor.getString(1).orEmpty().split('|'))
            } else null to emptyList<String>()
        }
        setLogDetails(habitId, day, note, time, tags)
    }

    /** Sustituye nota, hora (minutos desde medianoche) y etiquetas del registro. */
    fun setLogDetails(
        habitId: Long,
        day: LocalDate,
        note: String?,
        timeMinutes: Int?,
        tags: List<String>
    ) {
        val db = helper.writableDatabase
        val uuid = requireNotNull(habitUuid(db, habitId)) { "No existe el hábito local $habitId" }
        val value = currentValue(habitId, day) ?: return
        val clean = note?.trim()?.take(280)?.takeIf { it.isNotEmpty() }
        val cleanTime = timeMinutes?.takeIf { it in 0 until 24 * 60 }
        val cleanTags = cleanLogTags(tags)
        val values = ContentValues().apply {
            put("note", clean)
            if (cleanTime == null) putNull("time_minutes") else put("time_minutes", cleanTime)
            put("tags", cleanTags.joinToString("|"))
            put("updated_at", Instant.now().toString())
        }
        db.update("habit_logs", values, "habit_id = ? AND date = ?", arrayOf(habitId.toString(), day.toString()))
        SyncJournal.recordLocal(
            db,
            "log.set",
            JSONObject().apply {
                put("habit_id", uuid)
                put("date", day.toString())
                put("value", value)
                put("note", clean ?: JSONObject.NULL)
                put("time_minutes", cleanTime ?: JSONObject.NULL)
                put("tags", JSONArray(cleanTags))
            }
        )
    }

    fun setCheck(habitId: Long, day: LocalDate, done: Boolean) {
        setLogValue(habitId, day, if (done) 1.0 else null)
    }

    fun addStep(habit: Habit, day: LocalDate) {
        val db = helper.writableDatabase
        val current = currentValue(habit.id, day) ?: 0.0
        setValue(habit.id, day, current + habit.step)
        SyncJournal.recordLocal(
            db,
            "log.add",
            JSONObject().apply {
                put("habit_id", habit.uuid)
                put("date", day.toString())
                put("delta", habit.step)
            }
        )
    }

    fun addHabit(
        name: String,
        entryMode: EntryMode,
        unit: String,
        target: Double?,
        step: Double,
        iconKey: String,
        colorKey: String,
        goalDirection: GoalDirection = GoalDirection.AT_LEAST,
        scheduleMask: Int = 0,
        weeklyTarget: Int = 0
    ): Long {
        val db = helper.writableDatabase
        val nextPosition = db.rawQuery("SELECT COALESCE(MAX(position), -1) + 1 FROM habits", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
        val uuid = UUID.randomUUID().toString()
        val cleanSchedule = if (scheduleMask and 0x7f in 1..126) scheduleMask and 0x7f else 0
        val cleanWeekly = weeklyTarget.coerceIn(0, 7)
        val values = ContentValues().apply {
            put("uuid", uuid)
            put("name", name.trim())
            put("entry_mode", entryMode.name)
            put("unit", unit.trim())
            if (target == null) putNull("target") else put("target", target)
            put("step", step)
            put("icon_key", iconKey)
            put("color_key", colorKey)
            put("position", nextPosition)
            put("archived", 0)
            put("paused", 0)
            put("schedule_mask", cleanSchedule)
            put("weekly_target", cleanWeekly)
            put("goal_direction", goalDirection.wire())
            put("history", "[]")
            put("created_at", Instant.now().toString())
        }
        val id = db.insertOrThrow("habits", null, values)
        SyncJournal.recordLocal(
            db,
            "habit.upsert",
            JSONObject().apply {
                put("id", uuid)
                put("name", name.trim())
                put("entry_mode", entryMode.name)
                put("unit", unit.trim())
                if (target == null) put("target", JSONObject.NULL) else put("target", target)
                put("step", step)
                put("icon_key", iconKey)
                put("color_key", colorKey)
                put("position", nextPosition)
                put("archived", false)
                put("paused", false)
                put("schedule_mask", cleanSchedule)
                put("weekly_target", cleanWeekly)
                put("goal_direction", goalDirection.wire())
                put("history", JSONArray())
            }
        )
        return id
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
        goalDirection: GoalDirection = GoalDirection.AT_LEAST
    ) {
        val db = helper.writableDatabase
        val current = loadState().habits.firstOrNull { it.id == habitId }
            ?: error("No existe el hábito local $habitId")
        if (name.trim().isEmpty()) error("El hábito necesita un nombre.")
        val history = if (current.target != target || current.goalDirection != goalDirection) {
            appendHabitHistory(
                current.history,
                LocalDate.now(),
                current.scheduleMask,
                current.weeklyTarget,
                target,
                goalDirection
            )
        } else current.history
        val values = ContentValues().apply {
            put("name", name.trim())
            put("entry_mode", entryMode.name)
            put("unit", unit.trim())
            if (target == null) putNull("target") else put("target", target)
            put("step", step)
            put("icon_key", iconKey)
            put("color_key", colorKey)
            put("goal_direction", goalDirection.wire())
            put("history", habitHistoryToJson(history).toString())
        }
        db.update("habits", values, "id = ?", arrayOf(habitId.toString()))
        val updated = current.copy(
            name = name.trim(),
            entryMode = entryMode,
            unit = unit.trim(),
            target = target,
            step = step,
            iconKey = iconKey,
            colorKey = colorKey,
            goalDirection = goalDirection,
            history = history
        )
        SyncJournal.recordLocal(db, "habit.upsert", habitPayload(updated))
    }

    fun setHabitArchived(habitId: Long, archived: Boolean) {
        val db = helper.writableDatabase
        val current = loadState().habits.firstOrNull { it.id == habitId }
            ?: error("No existe el hábito local $habitId")
        db.update(
            "habits",
            ContentValues().apply { put("archived", if (archived) 1 else 0) },
            "id = ?",
            arrayOf(habitId.toString())
        )
        SyncJournal.recordLocal(
            db,
            "habit.upsert",
            habitPayload(current.copy(archived = archived))
        )
    }

    fun setHabitPaused(habitId: Long, paused: Boolean) {
        val db = helper.writableDatabase
        val current = loadState().habits.firstOrNull { it.id == habitId }
            ?: error("No existe el hábito local $habitId")
        db.update(
            "habits",
            ContentValues().apply { put("paused", if (paused) 1 else 0) },
            "id = ?",
            arrayOf(habitId.toString())
        )
        SyncJournal.recordLocal(
            db,
            "habit.upsert",
            habitPayload(current.copy(paused = paused))
        )
    }

    fun setHabitScheduleMask(habitId: Long, mask: Int) {
        val current = loadState().habits.firstOrNull { it.id == habitId } ?: return
        val clean = if (mask and 0x7f in 1..126) mask and 0x7f else 0
        if (current.scheduleMask == clean) return
        val history = appendHabitHistory(
            current.history,
            LocalDate.now(),
            clean,
            current.weeklyTarget,
            current.target,
            current.goalDirection
        )
        val db = helper.writableDatabase
        db.update(
            "habits",
            ContentValues().apply {
                put("schedule_mask", clean)
                put("history", habitHistoryToJson(history).toString())
            },
            "id = ?",
            arrayOf(habitId.toString())
        )
        SyncJournal.recordLocal(
            db,
            "habit.upsert",
            habitPayload(current.copy(scheduleMask = clean, history = history))
        )
    }

    fun setHabitWeeklyTarget(habitId: Long, weeklyTarget: Int) {
        val current = loadState().habits.firstOrNull { it.id == habitId } ?: return
        val clean = weeklyTarget.coerceIn(0, 7)
        if (current.weeklyTarget == clean) return
        val history = appendHabitHistory(
            current.history,
            LocalDate.now(),
            current.scheduleMask,
            clean,
            current.target,
            current.goalDirection
        )
        val db = helper.writableDatabase
        db.update(
            "habits",
            ContentValues().apply {
                put("weekly_target", clean)
                put("history", habitHistoryToJson(history).toString())
            },
            "id = ?",
            arrayOf(habitId.toString())
        )
        SyncJournal.recordLocal(
            db,
            "habit.upsert",
            habitPayload(current.copy(weeklyTarget = clean, history = history))
        )
    }

    fun moveHabit(habitId: Long, delta: Int) {
        val active = loadState().habits.filterNot { it.archived || it.paused }
        val index = active.indexOfFirst { it.id == habitId }
        if (index < 0) error("No existe el hábito local $habitId")
        val target = index + delta
        if (delta == 0 || target !in active.indices) return
        val current = active[index]
        val other = active[target]
        if (current.position == other.position) return
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.update(
                "habits",
                ContentValues().apply { put("position", other.position) },
                "id = ?",
                arrayOf(habitId.toString())
            )
            db.update(
                "habits",
                ContentValues().apply { put("position", current.position) },
                "id = ?",
                arrayOf(other.id.toString())
            )
            SyncJournal.recordLocal(
                db,
                "habit.upsert",
                habitPayload(current.copy(position = other.position))
            )
            SyncJournal.recordLocal(
                db,
                "habit.upsert",
                habitPayload(other.copy(position = current.position))
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteHabit(habitId: Long) {
        val db = helper.writableDatabase
        val uuid = habitUuid(db, habitId) ?: error("No existe el hábito local $habitId")
        db.delete("habit_logs", "habit_id = ?", arrayOf(habitId.toString()))
        db.delete("habits", "id = ?", arrayOf(habitId.toString()))
        SyncJournal.recordLocal(db, "habit.delete", JSONObject().put("id", uuid))
    }

    fun setDiaryPhotos(day: LocalDate, photos: List<String>) {
        val db = helper.writableDatabase
        val entry = loadState().diary[day]
            ?: error("Primero escribe una página con texto para añadirle fotos.")
        val clean = photos.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        require(clean.size <= MAX_DIARY_PHOTOS) { "Una página puede llevar hasta tres fotos." }
        db.update(
            "diary_entries",
            ContentValues().apply {
                put("photo_ids", clean.joinToString("|"))
                put("updated_at", Instant.now().toString())
            },
            "date = ?",
            arrayOf(day.toString())
        )
        SyncJournal.recordLocal(
            db,
            "diary.set",
            JSONObject().apply {
                put("date", day.toString())
                put("body", entry.body)
                put("tags", JSONArray(entry.tags))
                put("photo_ids", JSONArray(clean))
            }
        )
    }

    fun addDiaryPhoto(day: LocalDate, hash: String) {
        val entry = loadState().diary[day]
            ?: error("Primero escribe una página con texto para añadirle fotos.")
        if (hash !in entry.photos) {
            setDiaryPhotos(day, entry.photos + hash)
        }
    }

    fun removeDiaryPhoto(day: LocalDate, hash: String) {
        val entry = loadState().diary[day] ?: return
        setDiaryPhotos(day, entry.photos.filterNot { it == hash })
    }

    private fun habitPayload(habit: Habit): JSONObject = JSONObject().apply {
        put("id", habit.uuid)
        put("name", habit.name)
        put("entry_mode", habit.entryMode.name)
        put("unit", habit.unit)
        if (habit.target == null) put("target", JSONObject.NULL) else put("target", habit.target)
        put("step", habit.step)
        put("icon_key", habit.iconKey)
        put("color_key", habit.colorKey)
        put("position", habit.position)
        put("archived", habit.archived)
        put("paused", habit.paused)
        put("schedule_mask", habit.scheduleMask)
        put("weekly_target", habit.weeklyTarget)
        put("goal_direction", habit.goalDirection.wire())
        put("history", habitHistoryToJson(habit.history))
    }

    fun saveDiary(day: LocalDate, body: String, tags: List<String>) {
        val db = helper.writableDatabase
        val cleanBody = body.trim()
        if (cleanBody.isEmpty()) {
            db.delete("diary_entries", "date = ?", arrayOf(day.toString()))
            SyncJournal.recordLocal(
                db,
                "diary.delete",
                JSONObject().put("date", day.toString())
            )
            return
        }
        val existingPhotos = db.rawQuery(
            "SELECT photo_ids FROM diary_entries WHERE date = ?",
            arrayOf(day.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0).split("|").map { it.trim() }.filter { it.isNotEmpty() }
            } else {
                emptyList()
            }
        }
        val cleanTags = tags.map { it.trim().trimStart('#').lowercase() }.filter { it.isNotEmpty() }.distinct()
        val values = ContentValues().apply {
            put("date", day.toString())
            put("body", cleanBody)
            put("tags", cleanTags.joinToString("|"))
            put("photo_ids", existingPhotos.joinToString("|"))
            put("updated_at", Instant.now().toString())
        }
        db.insertWithOnConflict("diary_entries", null, values, SQLiteDatabase.CONFLICT_REPLACE)
        SyncJournal.recordLocal(
            db,
            "diary.set",
            JSONObject().apply {
                put("date", day.toString())
                put("body", cleanBody)
                put("tags", JSONArray(cleanTags))
                put("photo_ids", JSONArray(existingPhotos))
            }
        )
    }

    fun ensureJournalBaseline(today: LocalDate = LocalDate.now()) {
        val db = helper.writableDatabase
        if (!SyncJournal.anyJournalRows(db)) {
            SyncJournal.enqueueBaseline(db, loadState(today))
        }
    }

    fun outboxOperations(): List<Operation> =
        SyncJournal.outboxOperations(helper.readableDatabase)

    fun outboxCount(): Int =
        SyncJournal.outboxCount(helper.readableDatabase)

    fun ackOutbox(opIds: List<String>) {
        SyncJournal.ackOutbox(helper.writableDatabase, opIds)
    }

    fun applyRemoteOperation(op: Operation): Boolean =
        SyncJournal.applyRemote(helper.writableDatabase, op)

    fun rebuildFromServerOperations(operations: List<Operation>) {
        SyncJournal.rebuildFromServerOperations(helper.writableDatabase, operations)
    }

    fun exportBackupBundle(): BackupBundle {
        val base = BackupCodec.fromState(loadState())
        val hashes = base.diary.flatMap { it.photoIds }.toSet()
        val photos = hashes.sorted().mapNotNull { hash ->
            val file = PhotoStore.photoFile(appContext, hash)
            if (!file.exists()) return@mapNotNull null
            BackupPhoto(
                hash = hash,
                mime = "image/jpeg",
                data = Base64.getEncoder().encodeToString(file.readBytes())
            )
        }
        return base.copy(photos = photos)
    }

    fun exportBackupJson(): String = BackupCodec.toJson(exportBackupBundle())

    /**
     * Replaces all local entities with a previously validated backup and queues a new
     * baseline of operations. Pairing metadata (device id, token) is kept.
     */
    fun importBackupReplace(bundle: BackupBundle): ImportCounts {
        // Validate and store the embedded photos before touching the database, so
        // a corrupt file cannot leave the user without their previous data.
        bundle.photos.forEach { photo ->
            val bytes = try {
                Base64.getDecoder().decode(photo.data)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("Los datos de una foto no son base64 válido.")
            }
            PhotoStore.saveBytes(appContext, photo.hash, bytes)
        }
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            db.delete("habit_logs", null, null)
            db.delete("habits", null, null)
            db.delete("diary_entries", null, null)
            db.delete("applied_ops", null, null)
            db.delete("outbox", null, null)
            db.delete("sync_ops", null, null)
            db.delete("entity_versions", null, null)
            val now = Instant.now().toString()
            val idByUuid = mutableMapOf<String, Long>()
            bundle.habits.forEach { habit ->
                val values = ContentValues().apply {
                    put("uuid", habit.id)
                    put("name", habit.name.trim())
                    put("entry_mode", habit.entryMode.name)
                    put("unit", habit.unit.trim())
                    if (habit.target == null) putNull("target") else put("target", habit.target)
                    put("step", habit.step)
                    put("icon_key", habit.iconKey)
                    put("color_key", habit.colorKey)
                    put("position", habit.position)
                    put("archived", if (habit.archived) 1 else 0)
                    put("paused", if (habit.paused) 1 else 0)
                    put("schedule_mask", habit.scheduleMask and 0x7f)
                    put("weekly_target", habit.weeklyTarget.coerceIn(0, 7))
                    put("goal_direction", habit.goalDirection.wire())
                    put("history", habitHistoryToJson(habit.history).toString())
                    put("created_at", now)
                }
                idByUuid[habit.id] = db.insertOrThrow("habits", null, values)
            }
            bundle.logs.forEach { log ->
                val habitId = idByUuid[log.habitId]
                    ?: throw IllegalArgumentException("El registro apunta a un hábito ausente.")
                val values = ContentValues().apply {
                    put("habit_id", habitId)
                    put("date", log.date.toString())
                    put("value", log.value)
                    val note = log.note?.trim()?.takeIf { it.isNotEmpty() }
                    if (note == null) putNull("note") else put("note", note)
                    if (log.timeMinutes == null) putNull("time_minutes") else put("time_minutes", log.timeMinutes)
                    put("tags", cleanLogTags(log.tags).joinToString("|"))
                    put("updated_at", now)
                }
                db.insertWithOnConflict("habit_logs", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            var diaryCount = 0
            bundle.diary.forEach { entry ->
                val body = entry.body.trim()
                if (body.isEmpty()) return@forEach
                val tags = entry.tags
                    .map { it.trim().trimStart('#').lowercase() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .sorted()
                val values = ContentValues().apply {
                    put("date", entry.date.toString())
                    put("body", body)
                    put("tags", tags.joinToString("|"))
                    put("photo_ids", entry.photoIds.filter { it.isNotBlank() }.distinct().joinToString("|"))
                    put("updated_at", now)
                }
                db.insertWithOnConflict("diary_entries", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                diaryCount += 1
            }
            db.setTransactionSuccessful()
            SyncJournal.enqueueBaseline(db, loadState(LocalDate.now()))
            val referenced = bundle.diary.flatMap { it.photoIds }.toSet()
            PhotoStore.photosDir(appContext).listFiles()?.forEach { file ->
                val hash = file.name.removeSuffix(".jpg")
                if (file.name.endsWith(".jpg") && hash.matches(Regex("[0-9a-f]{64}")) &&
                    hash !in referenced
                ) {
                    file.delete()
                }
            }
            return ImportCounts(bundle.habits.size, bundle.logs.size, diaryCount, bundle.photos.size)
        } finally {
            db.endTransaction()
        }
    }

    fun deviceId(): String {
        val db = helper.writableDatabase
        db.rawQuery("SELECT value FROM meta WHERE key = 'device_id'", null).use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        val id = UUID.randomUUID().toString()
        db.insertWithOnConflict(
            "meta",
            null,
            ContentValues().apply {
                put("key", "device_id")
                put("value", id)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
        return id
    }

    private fun habitUuid(db: SQLiteDatabase, habitId: Long): String? {
        return db.rawQuery("SELECT uuid FROM habits WHERE id = ?", arrayOf(habitId.toString())).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    private fun setValue(habitId: Long, day: LocalDate, value: Double) {
        val db = helper.writableDatabase
        val details = db.rawQuery(
            "SELECT note, time_minutes, tags FROM habit_logs WHERE habit_id = ? AND date = ?",
            arrayOf(habitId.toString(), day.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                Triple(
                    cursor.getString(0),
                    if (cursor.isNull(1)) null else cursor.getInt(1),
                    cursor.getString(2)
                )
            } else null
        }
        val values = ContentValues().apply {
            put("habit_id", habitId)
            put("date", day.toString())
            put("value", value)
            put("note", details?.first)
            val time = details?.second
            if (time == null) putNull("time_minutes") else put("time_minutes", time)
            put("tags", details?.third ?: "")
            put("updated_at", Instant.now().toString())
        }
        db.insertWithOnConflict("habit_logs", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun clearValue(habitId: Long, day: LocalDate) {
        helper.writableDatabase.delete("habit_logs", "habit_id = ? AND date = ?", arrayOf(habitId.toString(), day.toString()))
    }

    private fun currentValue(habitId: Long, day: LocalDate): Double? {
        val db = helper.readableDatabase
        return db.rawQuery(
            "SELECT value FROM habit_logs WHERE habit_id = ? AND date = ?",
            arrayOf(habitId.toString(), day.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getDouble(0) else null
        }
    }

private fun Cursor.toHabit(): Habit {
        val targetIndex = getColumnIndexOrThrow("target")
        return Habit(
            id = getLong(getColumnIndexOrThrow("id")),
            uuid = getString(getColumnIndexOrThrow("uuid")),
            name = getString(getColumnIndexOrThrow("name")),
            entryMode = EntryMode.valueOf(getString(getColumnIndexOrThrow("entry_mode"))),
            unit = getString(getColumnIndexOrThrow("unit")),
            target = if (isNull(targetIndex)) null else getDouble(targetIndex),
            step = getDouble(getColumnIndexOrThrow("step")),
            iconKey = getString(getColumnIndexOrThrow("icon_key")),
            colorKey = getString(getColumnIndexOrThrow("color_key")),
            position = getInt(getColumnIndexOrThrow("position")),
            archived = getInt(getColumnIndexOrThrow("archived")) == 1,
            paused = getInt(getColumnIndexOrThrow("paused")) == 1,
            scheduleMask = getInt(getColumnIndexOrThrow("schedule_mask")) and 0x7f,
            weeklyTarget = getInt(getColumnIndexOrThrow("weekly_target")).coerceIn(0, 7),
            goalDirection = GoalDirection.fromWire(getString(getColumnIndexOrThrow("goal_direction"))),
            history = habitHistoryFromJson(
                runCatching {
                    JSONArray(getString(getColumnIndexOrThrow("history")))
                }.getOrNull()
            )
        )
    }
}

fun cleanLogTags(tags: Iterable<String>): List<String> =
    tags.map { it.trim().trimStart('#').lowercase().replace("|", "").take(24) }
        .filter { it.isNotEmpty() }
        .sorted()
        .distinct()
        .take(5)
