package app.astronium.mobile.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

class AstroniumDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    "astronium.db",
    null,
    DATABASE_VERSION
) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE habits(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uuid TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                entry_mode TEXT NOT NULL,
                unit TEXT NOT NULL DEFAULT '',
                target REAL,
                step REAL NOT NULL DEFAULT 1.0,
                icon_key TEXT NOT NULL,
                color_key TEXT NOT NULL,
                position INTEGER NOT NULL DEFAULT 0,
                archived INTEGER NOT NULL DEFAULT 0,
                paused INTEGER NOT NULL DEFAULT 0,
                schedule_mask INTEGER NOT NULL DEFAULT 0,
                weekly_target INTEGER NOT NULL DEFAULT 0,
                goal_direction TEXT NOT NULL DEFAULT 'at_least',
                history TEXT NOT NULL DEFAULT '[]',
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE habit_logs(
                habit_id INTEGER NOT NULL,
                date TEXT NOT NULL,
                value REAL NOT NULL,
                note TEXT,
                time_minutes INTEGER,
                tags TEXT NOT NULL DEFAULT '',
                updated_at TEXT NOT NULL,
                PRIMARY KEY(habit_id, date),
                FOREIGN KEY(habit_id) REFERENCES habits(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX habit_logs_date_idx ON habit_logs(date)")
        db.execSQL(
            """
            CREATE TABLE diary_entries(
                date TEXT PRIMARY KEY,
                body TEXT NOT NULL,
                tags TEXT NOT NULL DEFAULT '',
                photo_ids TEXT NOT NULL DEFAULT '',
                updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        ensureSyncSchema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE habits ADD COLUMN uuid TEXT")
            val ids = mutableListOf<Long>()
            db.rawQuery("SELECT id FROM habits", null).use { cursor ->
                while (cursor.moveToNext()) ids += cursor.getLong(0)
            }
            ids.forEach { id ->
                db.execSQL(
                    "UPDATE habits SET uuid = ? WHERE id = ?",
                    arrayOf(UUID.randomUUID().toString(), id)
                )
            }
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE diary_entries ADD COLUMN photo_ids TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE habits ADD COLUMN paused INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE habits ADD COLUMN schedule_mask INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE habits ADD COLUMN goal_direction TEXT NOT NULL DEFAULT 'at_least'")
        }
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE habits ADD COLUMN history TEXT NOT NULL DEFAULT '[]'")
        }
        if (oldVersion < 8) {
            db.execSQL("ALTER TABLE habits ADD COLUMN weekly_target INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 9) {
            db.execSQL("ALTER TABLE habit_logs ADD COLUMN time_minutes INTEGER")
            db.execSQL("ALTER TABLE habit_logs ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
        }
        ensureSyncSchema(db)
    }

    private fun ensureSyncSchema(db: SQLiteDatabase) {
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS habits_uuid_idx ON habits(uuid)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_ops(
                seq INTEGER PRIMARY KEY AUTOINCREMENT,
                op_id TEXT NOT NULL UNIQUE,
                device_id TEXT NOT NULL,
                wall_ms INTEGER NOT NULL,
                counter INTEGER NOT NULL,
                kind TEXT NOT NULL,
                payload TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS outbox(
                op_id TEXT PRIMARY KEY,
                device_id TEXT NOT NULL,
                wall_ms INTEGER NOT NULL,
                counter INTEGER NOT NULL,
                kind TEXT NOT NULL,
                payload TEXT NOT NULL,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS applied_ops(op_id TEXT PRIMARY KEY)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS entity_versions(
                entity_key TEXT PRIMARY KEY,
                wall_ms INTEGER NOT NULL,
                counter INTEGER NOT NULL,
                device_id TEXT NOT NULL,
                op_id TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    companion object {
        const val DATABASE_VERSION = 10
    }
}
