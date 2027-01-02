package app.astronium.mobile.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import app.astronium.mobile.core.AppState
import app.astronium.mobile.core.EntryMode
import app.astronium.mobile.core.GoalDirection
import app.astronium.mobile.core.tagsOn
import app.astronium.mobile.core.timeOn
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * Registro de cambios y resolución de conflictos entre dispositivos.
 *
 * La entidad sincronizada se decide por last-write-wins (LWW) usando la
 * tupla (wall_ms, counter, device_id, op_id) de cada operación. Borrar un
 * hábito, un registro o una nota no elimina la versión: deja una tombstone
 * en `entity_versions` para que un dispositivo atrasado no la resucite.
 * Las operaciones antiguas siguen siendo idempotentes por `op_id`.
 */
data class Operation(
    val opId: String,
    val deviceId: String,
    val wallMs: Long,
    val counter: Long,
    val kind: String,
    val payload: JSONObject
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("v", 1)
        put("op_id", opId)
        put("device_id", deviceId)
        put("stamp", JSONObject().apply {
            put("wall_ms", wallMs)
            put("counter", counter)
        })
        put("kind", kind)
        put("payload", payload)
    }

    companion object {
        fun fromJson(json: JSONObject): Operation {
            val stamp = json.getJSONObject("stamp")
            return Operation(
                opId = json.getString("op_id"),
                deviceId = json.getString("device_id"),
                wallMs = stamp.getLong("wall_ms"),
                counter = stamp.getLong("counter"),
                kind = json.getString("kind"),
                payload = json.getJSONObject("payload")
            )
        }
    }
}

/**
 * Local operation journal. Every local edit becomes an idempotent operation in `outbox`;
 * remote operations pass through `applyRemote` exactly once via `applied_ops`.
 */
internal object SyncJournal {
    fun recordLocal(db: SQLiteDatabase, kind: String, payload: JSONObject): Operation {
        val deviceId = getOrCreateDeviceId(db)
        val (wallMs, counter) = nextStamp(db)
        val op = Operation(
            opId = UUID.randomUUID().toString(),
            deviceId = deviceId,
            wallMs = wallMs,
            counter = counter,
            kind = kind,
            payload = payload
        )
        val values = ContentValues().apply {
            put("op_id", op.opId)
            put("device_id", op.deviceId)
            put("wall_ms", op.wallMs)
            put("counter", op.counter)
            put("kind", op.kind)
            put("payload", op.payload.toString())
            put("created_at", Instant.now().toString())
        }
        db.insertOrThrow("outbox", null, values)
        db.insertWithOnConflict(
            "applied_ops",
            null,
            ContentValues().apply { put("op_id", op.opId) },
            SQLiteDatabase.CONFLICT_IGNORE
        )
        syncEntityKey(op.kind, op.payload)?.let { rememberEntityVersion(db, it, op) }
        return op
    }

    fun outboxOperations(db: SQLiteDatabase): List<Operation> {
        val result = mutableListOf<Operation>()
        db.rawQuery(
            "SELECT op_id, device_id, wall_ms, counter, kind, payload FROM outbox ORDER BY rowid ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += Operation(
                    opId = cursor.getString(0),
                    deviceId = cursor.getString(1),
                    wallMs = cursor.getLong(2),
                    counter = cursor.getLong(3),
                    kind = cursor.getString(4),
                    payload = JSONObject(cursor.getString(5))
                )
            }
        }
        return result
    }

    fun outboxCount(db: SQLiteDatabase): Int {
        return db.rawQuery("SELECT COUNT(*) FROM outbox", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    fun ackOutbox(db: SQLiteDatabase, opIds: List<String>) {
        opIds.forEach { opId ->
            db.delete("outbox", "op_id = ?", arrayOf(opId))
        }
    }

    fun anyJournalRows(db: SQLiteDatabase): Boolean {
        return db.rawQuery(
            "SELECT (SELECT COUNT(*) FROM outbox) + (SELECT COUNT(*) FROM applied_ops)",
            null
        ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) > 0 }
    }

    fun applyRemote(db: SQLiteDatabase, op: Operation): Boolean {
        val exists = db.rawQuery(
            "SELECT 1 FROM applied_ops WHERE op_id = ?",
            arrayOf(op.opId)
        ).use { cursor -> cursor.moveToFirst() }
        if (exists) return false

        db.beginTransaction()
        try {
            observeStamp(db, op)
            val key = syncEntityKey(op.kind, op.payload)
            if (key == null || shouldApplyRemote(db, key, op)) {
                applyOperationBody(db, op)
                if (key != null) rememberEntityVersion(db, key, op)
            }
            db.insertOrThrow(
                "applied_ops",
                null,
                ContentValues().apply { put("op_id", op.opId) }
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return true
    }

    private fun applyOperationBody(db: SQLiteDatabase, op: Operation) {
        when (op.kind) {
            "habit.upsert" -> applyHabitUpsert(db, op.payload)
            "habit.delete" -> {
                val uuid = op.payload.getString("id")
                db.delete("habits", "uuid = ?", arrayOf(uuid))
            }
            "log.set" -> applyLogSet(db, op.payload)
            "log.add" -> applyLogAdd(db, op.payload)
            "diary.set" -> applyDiarySet(db, op.payload)
            "diary.delete" -> {
                db.delete("diary_entries", "date = ?", arrayOf(op.payload.getString("date")))
            }
            else -> throw IllegalArgumentException("Tipo de operación desconocido: ${op.kind}")
        }
    }

    /**
     * Replace local data with a clean replay of the host's ordered operation log.
     * The host applies the client's outbox before returning the log, so the outbox is
     * consumed only after a completely successful rebuild.
     */
    fun rebuildFromServerOperations(db: SQLiteDatabase, operations: List<Operation>) {
        db.beginTransaction()
        try {
            db.delete("habit_logs", null, null)
            db.delete("habits", null, null)
            db.delete("diary_entries", null, null)
            db.delete("applied_ops", null, null)
            db.delete("entity_versions", null, null)
            for (op in operations) {
                observeStamp(db, op)
                val key = syncEntityKey(op.kind, op.payload)
                if (key == null || shouldApplyRemote(db, key, op)) {
                    applyOperationBody(db, op)
                    if (key != null) rememberEntityVersion(db, key, op)
                }
                db.insertOrThrow(
                    "applied_ops",
                    null,
                    ContentValues().apply { put("op_id", op.opId) }
                )
            }
            db.delete("outbox", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun applyHabitUpsert(db: SQLiteDatabase, payload: JSONObject) {
        val uuid = payload.getString("id")
        val mode = EntryMode.valueOf(payload.getString("entry_mode"))
        val values = ContentValues().apply {
            put("uuid", uuid)
            put("name", payload.getString("name"))
            put("entry_mode", mode.name)
            put("unit", payload.optString("unit"))
            if (payload.isNull("target")) putNull("target") else put("target", payload.getDouble("target"))
            put("step", payload.optDouble("step", 1.0))
            put("icon_key", payload.optString("icon_key", "leaf"))
            put("color_key", payload.optString("color_key", "sage"))
            put("position", payload.optInt("position", 0))
            put("archived", if (payload.optBoolean("archived", false)) 1 else 0)
            put("paused", if (payload.optBoolean("paused", false)) 1 else 0)
            val mask = payload.optInt("schedule_mask", 0) and 0x7f
            put("schedule_mask", if (mask == 0x7f) 0 else mask)
            put("weekly_target", payload.optInt("weekly_target", 0).coerceIn(0, 7))
            put("goal_direction", GoalDirection.fromWire(payload.optString("goal_direction")).wire())
            if (payload.has("history")) {
                put("history", habitHistoryToJson(habitHistoryFromJson(payload.optJSONArray("history"))).toString())
            }
        }
        val existing = db.rawQuery("SELECT id FROM habits WHERE uuid = ?", arrayOf(uuid)).use {
            if (it.moveToFirst()) it.getLong(0) else null
        }
        if (existing != null) {
            db.update("habits", values, "id = ?", arrayOf(existing.toString()))
        } else {
            values.put("created_at", Instant.now().toString())
            db.insertOrThrow("habits", null, values)
        }
    }

    private fun habitIdForUuid(db: SQLiteDatabase, uuid: String): Long? {
        return db.rawQuery("SELECT id FROM habits WHERE uuid = ?", arrayOf(uuid)).use {
            if (it.moveToFirst()) it.getLong(0) else null
        }
    }

    private fun applyLogSet(db: SQLiteDatabase, payload: JSONObject) {
        val habitId = habitIdForUuid(db, payload.getString("habit_id"))
            ?: error("log.set para hábito desconocido: ${payload.getString("habit_id")}")
        val day = payload.getString("date")
        if (payload.isNull("value")) {
            db.delete("habit_logs", "habit_id = ? AND date = ?", arrayOf(habitId.toString(), day))
            return
        }
        val existing = db.rawQuery(
            "SELECT note, time_minutes, tags FROM habit_logs WHERE habit_id = ? AND date = ?",
            arrayOf(habitId.toString(), day)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                Triple(
                    cursor.getString(0),
                    if (cursor.isNull(1)) null else cursor.getInt(1),
                    cursor.getString(2)
                )
            } else null
        }
        val note = if (payload.has("note")) {
            if (payload.isNull("note")) null
            else payload.optString("note").trim().take(280).takeIf { it.isNotEmpty() }
        } else {
            existing?.first
        }
        val timeMinutes = if (payload.has("time_minutes")) {
            if (payload.isNull("time_minutes")) null
            else payload.optInt("time_minutes").takeIf { it in 0 until 24 * 60 }
        } else {
            existing?.second
        }
        val tags = if (payload.has("tags")) {
            val array = payload.optJSONArray("tags") ?: JSONArray()
            cleanLogTags((0 until array.length()).map { array.optString(it) })
        } else {
            cleanLogTags(existing?.third.orEmpty().split('|'))
        }
        val values = ContentValues().apply {
            put("habit_id", habitId)
            put("date", day)
            put("value", payload.getDouble("value"))
            put("note", note)
            if (timeMinutes == null) putNull("time_minutes") else put("time_minutes", timeMinutes)
            put("tags", tags.joinToString("|"))
            put("updated_at", Instant.now().toString())
        }
        db.insertWithOnConflict("habit_logs", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun applyLogAdd(db: SQLiteDatabase, payload: JSONObject) {
        val habitId = habitIdForUuid(db, payload.getString("habit_id"))
            ?: error("log.add para hábito desconocido: ${payload.getString("habit_id")}")
        val day = payload.getString("date")
        val delta = payload.optDouble("delta", 0.0)
        val current = db.rawQuery(
            "SELECT value, note, time_minutes, tags FROM habit_logs WHERE habit_id = ? AND date = ?",
            arrayOf(habitId.toString(), day)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                listOf<Any?>(
                    cursor.getDouble(0),
                    cursor.getString(1),
                    if (cursor.isNull(2)) null else cursor.getInt(2),
                    cursor.getString(3)
                )
            } else null
        }
        val values = ContentValues().apply {
            put("habit_id", habitId)
            put("date", day)
            put("value", (current?.get(0) as? Double ?: 0.0) + delta)
            put("note", current?.get(1) as? String)
            val minutes = current?.get(2) as? Int
            if (minutes == null) putNull("time_minutes") else put("time_minutes", minutes)
            put("tags", (current?.get(3) as? String).orEmpty())
            put("updated_at", Instant.now().toString())
        }
        db.insertWithOnConflict("habit_logs", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun applyDiarySet(db: SQLiteDatabase, payload: JSONObject) {
        val body = payload.getString("body").trim()
        val day = payload.getString("date")
        if (body.isEmpty()) {
            db.delete("diary_entries", "date = ?", arrayOf(day))
            return
        }
        val tags = payload.optJSONArray("tags") ?: JSONArray()
        val cleanTags = mutableSetOf<String>()
        for (i in 0 until tags.length()) {
            val tag = tags.optString(i).trim().trimStart('#').lowercase()
            if (tag.isNotEmpty()) cleanTags += tag
        }
        val photos = payload.optJSONArray("photo_ids") ?: JSONArray()
        val cleanPhotos = mutableSetOf<String>()
        for (i in 0 until photos.length()) {
            val photo = photos.optString(i).trim()
            if (photo.isNotEmpty()) cleanPhotos += photo
        }
        val values = ContentValues().apply {
            put("date", day)
            put("body", body)
            put("tags", cleanTags.sorted().joinToString("|"))
            put("photo_ids", cleanPhotos.take(MAX_DIARY_PHOTOS).joinToString("|"))
            put("updated_at", Instant.now().toString())
        }
        db.insertWithOnConflict("diary_entries", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun syncEntityKey(kind: String, payload: JSONObject): String? {
        return when (kind) {
            "habit.upsert", "habit.delete" ->
                payload.optString("id").takeIf { it.isNotEmpty() }?.let { "habit:$it" }
            "log.set", "log.add" -> {
                val habitId = payload.optString("habit_id").takeIf { it.isNotEmpty() } ?: return null
                val day = payload.optString("date").takeIf { it.isNotEmpty() } ?: return null
                "log:$habitId:$day"
            }
            "diary.set", "diary.delete" ->
                payload.optString("date").takeIf { it.isNotEmpty() }?.let { "diary:$it" }
            else -> null
        }
    }

    private fun shouldApplyRemote(db: SQLiteDatabase, key: String, op: Operation): Boolean {
        db.rawQuery(
            "SELECT wall_ms, counter, device_id, op_id FROM entity_versions WHERE entity_key = ?",
            arrayOf(key)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return true
            val wall = cursor.getLong(0)
            val counter = cursor.getLong(1)
            val device = cursor.getString(2)
            val opId = cursor.getString(3)
            return op.wallMs > wall ||
                (op.wallMs == wall && op.counter > counter) ||
                (op.wallMs == wall && op.counter == counter && op.deviceId > device) ||
                (op.wallMs == wall && op.counter == counter && op.deviceId == device && op.opId > opId)
        }
    }

    private fun rememberEntityVersion(db: SQLiteDatabase, key: String, op: Operation) {
        db.insertWithOnConflict(
            "entity_versions",
            null,
            ContentValues().apply {
                put("entity_key", key)
                put("wall_ms", op.wallMs)
                put("counter", op.counter)
                put("device_id", op.deviceId)
                put("op_id", op.opId)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    private fun observeStamp(db: SQLiteDatabase, op: Operation) {
        val lastWall = getMeta(db, "hlc_wall_ms")?.toLongOrNull() ?: 0L
        val lastCounter = getMeta(db, "hlc_counter")?.toLongOrNull() ?: 0L
        if (op.wallMs > lastWall || (op.wallMs == lastWall && op.counter > lastCounter)) {
            setMeta(db, "hlc_wall_ms", op.wallMs.toString())
            setMeta(db, "hlc_counter", op.counter.toString())
        }
    }

    private fun getOrCreateDeviceId(db: SQLiteDatabase): String {
        getMeta(db, "device_id")?.takeIf { it.isNotBlank() }?.let { return it }
        val id = UUID.randomUUID().toString()
        setMeta(db, "device_id", id)
        return id
    }

    private fun nextStamp(db: SQLiteDatabase): Pair<Long, Long> {
        val lastWall = getMeta(db, "hlc_wall_ms")?.toLongOrNull() ?: 0L
        val lastCounter = getMeta(db, "hlc_counter")?.toLongOrNull() ?: 0L
        val now = System.currentTimeMillis()
        val wall = if (now > lastWall) now else lastWall
        val counter = if (now > lastWall) 0L else lastCounter + 1L
        setMeta(db, "hlc_wall_ms", wall.toString())
        setMeta(db, "hlc_counter", counter.toString())
        return wall to counter
    }

    private fun getMeta(db: SQLiteDatabase, key: String): String? {
        return db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun setMeta(db: SQLiteDatabase, key: String, value: String) {
        db.insertWithOnConflict(
            "meta",
            null,
            ContentValues().apply {
                put("key", key)
                put("value", value)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun enqueueBaseline(db: SQLiteDatabase, state: AppState) {
        val byId = mutableMapOf<Long, String>()
        state.habits.forEach { habit ->
            byId[habit.id] = habit.uuid
            recordLocal(
                db,
                "habit.upsert",
                JSONObject().apply {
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
            )
        }
        state.logs.forEach { (habitId, logs) ->
            val uuid = byId[habitId] ?: return@forEach
            logs.forEach { (day, value) ->
                recordLocal(
                    db,
                    "log.set",
                    JSONObject().apply {
                        put("habit_id", uuid)
                        put("date", day.toString())
                        put("value", value)
                        state.logNotes[habitId]?.get(day)?.let { note -> put("note", note) }
                        state.timeOn(habitId, day)?.let { minutes -> put("time_minutes", minutes) }
                        state.tagsOn(habitId, day).takeIf { it.isNotEmpty() }?.let { tags -> put("tags", JSONArray(tags)) }
                    }
                )
            }
        }
        state.diary.forEach { (day, entry) ->
            recordLocal(
                db,
                "diary.set",
                JSONObject().apply {
                    put("date", day.toString())
                    put("body", entry.body)
                    put("tags", JSONArray(entry.tags))
                }
            )
        }
    }
}
