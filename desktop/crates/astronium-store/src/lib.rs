use astronium_core::{AppState, DiaryEntry, EntryMode, GoalDirection, Habit, HabitChange};
use astronium_protocol::{
    BackupBundle, BackupDiary, BackupHabit, BackupHabitChange, BackupLog, Operation, Stamp, BACKUP_FORMAT,
    BACKUP_VERSION,
};
use base64::Engine as _;
use chrono::{Datelike, NaiveDate, Utc};
use rusqlite::{params, Connection, OptionalExtension};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, HashMap, HashSet};
use std::path::Path;
use uuid::Uuid;

pub const MAX_DIARY_PHOTOS: usize = 3;
pub const MAX_LOG_NOTE_CHARS: usize = 280;
pub const MAX_LOG_TAGS: usize = 5;
pub const MAX_LOG_TAG_CHARS: usize = 24;

/// The entity whose last-write-wins clock is affected by an operation.
fn operation_entity_key(kind: &str, payload: &Value) -> Option<String> {
    let field = |name: &str| payload.get(name).and_then(Value::as_str);
    match kind {
        "habit.upsert" | "habit.delete" => field("id").map(|id| format!("habit:{id}")),
        "log.set" | "log.add" => Some(format!("log:{}:{}", field("habit_id")?, field("date")?)),
        "diary.set" | "diary.delete" => field("date").map(|date| format!("diary:{date}")),
        _ => None,
    }
}

fn clean_log_note(note: Option<&str>) -> Option<String> {
    note.map(str::trim)
        .filter(|note| !note.is_empty())
        .map(|note| note.chars().take(MAX_LOG_NOTE_CHARS).collect())
}

pub fn clean_log_tags(tags: &[String]) -> Vec<String> {
    let mut clean: Vec<String> = tags
        .iter()
        .map(|tag| {
            tag.trim()
                .trim_start_matches('#')
                .to_lowercase()
                .replace('|', "")
        })
        .filter(|tag| !tag.is_empty())
        .map(|tag| tag.chars().take(MAX_LOG_TAG_CHARS).collect::<String>())
        .collect();
    clean.sort();
    clean.dedup();
    clean.truncate(MAX_LOG_TAGS);
    clean
}

fn clean_log_time(minutes: Option<u32>) -> Option<u32> {
    minutes.filter(|minutes| *minutes < 24 * 60)
}

fn parse_log_tags(raw: &str) -> Vec<String> {
    clean_log_tags(
        &raw.split('|')
            .map(str::to_string)
            .collect::<Vec<String>>(),
    )
}

const SCHEMA: &str = r#"
CREATE TABLE IF NOT EXISTS habits(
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
);
CREATE TABLE IF NOT EXISTS habit_logs(
    habit_id INTEGER NOT NULL,
    date TEXT NOT NULL,
    value REAL NOT NULL,
    note TEXT,
    time_minutes INTEGER,
    tags TEXT NOT NULL DEFAULT '',
    updated_at TEXT NOT NULL,
    PRIMARY KEY(habit_id, date),
    FOREIGN KEY(habit_id) REFERENCES habits(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS habit_logs_date_idx ON habit_logs(date);
CREATE TABLE IF NOT EXISTS diary_entries(
    date TEXT PRIMARY KEY,
    body TEXT NOT NULL,
    tags TEXT NOT NULL DEFAULT '',
    photo_ids TEXT NOT NULL DEFAULT '',
    updated_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS sync_ops(
    seq INTEGER PRIMARY KEY AUTOINCREMENT,
    op_id TEXT NOT NULL UNIQUE,
    device_id TEXT NOT NULL,
    wall_ms INTEGER NOT NULL,
    counter INTEGER NOT NULL,
    kind TEXT NOT NULL,
    payload TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS outbox(
    op_id TEXT PRIMARY KEY,
    device_id TEXT NOT NULL,
    wall_ms INTEGER NOT NULL,
    counter INTEGER NOT NULL,
    kind TEXT NOT NULL,
    payload TEXT NOT NULL,
    created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS applied_ops(op_id TEXT PRIMARY KEY);
-- Last-write-wins clock per entity. A delete leaves its row here as a tombstone.
CREATE TABLE IF NOT EXISTS entity_versions(
    entity_key TEXT PRIMARY KEY,
    wall_ms INTEGER NOT NULL,
    counter INTEGER NOT NULL,
    device_id TEXT NOT NULL,
    op_id TEXT NOT NULL
);
"#;

pub struct Repository {
    conn: Connection,
}

impl Repository {
    pub fn open(path: impl AsRef<Path>) -> rusqlite::Result<Self> {
        let conn = Connection::open(path)?;
        Self::from_connection(conn)
    }

    pub fn open_in_memory() -> rusqlite::Result<Self> {
        let conn = Connection::open_in_memory()?;
        Self::from_connection(conn)
    }

    fn from_connection(conn: Connection) -> rusqlite::Result<Self> {
        conn.pragma_update(None, "foreign_keys", "ON")?;
        conn.busy_timeout(std::time::Duration::from_secs(4))?;
        let _ = conn.pragma_update(None, "journal_mode", "WAL");
        conn.execute_batch(SCHEMA)?;
        ensure_uuid_column(&conn)?;
        ensure_diary_photo_column(&conn)?;
        ensure_habit_pause_column(&conn)?;
        ensure_habit_schedule_column(&conn)?;
        ensure_habit_weekly_column(&conn)?;
        ensure_habit_direction_column(&conn)?;
        ensure_habit_history_column(&conn)?;
        ensure_log_metadata_columns(&conn)?;
        Ok(Self { conn })
    }

    // ---- Sync journal -----------------------------------------------------

    pub fn get_or_create_device_id(&mut self) -> rusqlite::Result<String> {
        if let Some(existing) = self.meta_get("device_id")? {
            if !existing.trim().is_empty() {
                return Ok(existing);
            }
        }
        let id = Uuid::new_v4().to_string();
        self.meta_set("device_id", &id)?;
        Ok(id)
    }

    pub fn meta_get(&self, key: &str) -> rusqlite::Result<Option<String>> {
        self.conn
            .query_row(
                "SELECT value FROM meta WHERE key = ?1",
                params![key],
                |row| row.get(0),
            )
            .optional()
    }

    pub fn meta_set(&mut self, key: &str, value: &str) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO meta(key, value) VALUES (?1, ?2)
             ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            params![key, value],
        )?;
        Ok(())
    }

    pub fn get_or_create_host_token(&mut self) -> rusqlite::Result<String> {
        if let Some(token) = self.meta_get("host_token")? {
            if token.len() >= 24 {
                return Ok(token);
            }
        }
        let token = format!(
            "{}{}",
            Uuid::new_v4().simple(),
            Uuid::new_v4().simple()
        );
        self.meta_set("host_token", &token)?;
        Ok(token)
    }

    pub fn get_or_create_pair_code(&mut self) -> rusqlite::Result<String> {
        if let Some(code) = self.meta_get("pair_code")? {
            if code.len() == 6 && code.chars().all(|c| c.is_ascii_digit()) {
                return Ok(code);
            }
        }
        let code = new_pair_code();
        self.meta_set("pair_code", &code)?;
        Ok(code)
    }

    pub fn rotate_pair_code(&mut self) -> rusqlite::Result<String> {
        let code = new_pair_code();
        self.meta_set("pair_code", &code)?;
        Ok(code)
    }

    fn next_stamp(&mut self) -> rusqlite::Result<Stamp> {
        let last_wall = self
            .meta_get("hlc_wall_ms")?
            .and_then(|v| v.parse::<i64>().ok())
            .unwrap_or(0);
        let last_counter = self
            .meta_get("hlc_counter")?
            .and_then(|v| v.parse::<i64>().ok())
            .unwrap_or(0);
        let now = Utc::now().timestamp_millis();
        let (wall_ms, counter) = if now > last_wall {
            (now, 0)
        } else {
            (last_wall, last_counter + 1)
        };
        self.meta_set("hlc_wall_ms", &wall_ms.to_string())?;
        self.meta_set("hlc_counter", &counter.to_string())?;
        Ok(Stamp { wall_ms, counter })
    }

    fn observe_stamp(&mut self, stamp: &Stamp) -> rusqlite::Result<()> {
        let last_wall = self
            .meta_get("hlc_wall_ms")?
            .and_then(|v| v.parse::<i64>().ok())
            .unwrap_or(0);
        let last_counter = self
            .meta_get("hlc_counter")?
            .and_then(|v| v.parse::<i64>().ok())
            .unwrap_or(0);
        if stamp.wall_ms > last_wall
            || (stamp.wall_ms == last_wall && stamp.counter > last_counter)
        {
            self.meta_set("hlc_wall_ms", &stamp.wall_ms.to_string())?;
            self.meta_set("hlc_counter", &stamp.counter.to_string())?;
        }
        Ok(())
    }

    fn should_apply_remote(&self, op: &Operation) -> rusqlite::Result<bool> {
        let Some(key) = operation_entity_key(&op.kind, &op.payload) else {
            return Ok(true);
        };
        let existing: Option<(i64, i64, String, String)> = self
            .conn
            .query_row(
                "SELECT wall_ms, counter, device_id, op_id FROM entity_versions WHERE entity_key = ?1",
                params![key],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?)),
            )
            .optional()?;
        Ok(match existing {
            None => true,
            Some((wall, counter, device, op_id)) => {
                (op.stamp.wall_ms, op.stamp.counter, op.device_id.as_str(), op.op_id.as_str())
                    > (wall, counter, device.as_str(), op_id.as_str())
            }
        })
    }

    fn remember_entity_version(&mut self, key: &str, op: &Operation) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO entity_versions(entity_key, wall_ms, counter, device_id, op_id)
             VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT(entity_key) DO UPDATE SET wall_ms = excluded.wall_ms,
                 counter = excluded.counter, device_id = excluded.device_id,
                 op_id = excluded.op_id",
            params![key, op.stamp.wall_ms, op.stamp.counter, op.device_id, op.op_id],
        )?;
        Ok(())
    }

    fn record_local_operation(
        &mut self,
        kind: &str,
        payload: Value,
    ) -> rusqlite::Result<Operation> {
        let device_id = self.get_or_create_device_id()?;
        let stamp = self.next_stamp()?;
        let op = Operation::new(
            Uuid::new_v4().to_string(),
            device_id,
            stamp,
            kind,
            payload,
        );
        let payload_text = serde_json::to_string(&op.payload).map_err(json_error)?;
        self.conn.execute(
            "INSERT INTO outbox(op_id, device_id, wall_ms, counter, kind, payload, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
            params![
                op.op_id,
                op.device_id,
                op.stamp.wall_ms,
                op.stamp.counter,
                op.kind,
                payload_text,
                Utc::now().to_rfc3339()
            ],
        )?;
        self.conn.execute(
            "INSERT OR IGNORE INTO applied_ops(op_id) VALUES (?1)",
            params![op.op_id],
        )?;
        if let Some(key) = operation_entity_key(&op.kind, &op.payload) {
            self.remember_entity_version(&key, &op)?;
        }
        Ok(op)
    }

    pub fn outbox_count(&self) -> rusqlite::Result<i64> {
        self.conn
            .query_row("SELECT COUNT(*) FROM outbox", [], |row| row.get(0))
    }

    pub fn outbox_operations(&self) -> rusqlite::Result<Vec<Operation>> {
        let mut stmt = self.conn.prepare(
            "SELECT op_id, device_id, wall_ms, counter, kind, payload
             FROM outbox ORDER BY rowid ASC",
        )?;
        let rows = stmt.query_map([], operation_from_row)?;
        rows.collect()
    }

    pub fn ack_outbox(&mut self, op_ids: &[String]) -> rusqlite::Result<usize> {
        let mut removed = 0;
        for op_id in op_ids {
            removed += self
                .conn
                .execute("DELETE FROM outbox WHERE op_id = ?1", params![op_id])?;
        }
        Ok(removed)
    }

    /// The host promotes its own queued edits into the ordered server log.
    pub fn flush_outbox_to_server_log(&mut self) -> rusqlite::Result<usize> {
        let ops = self.outbox_operations()?;
        if ops.is_empty() {
            return Ok(0);
        }
        let tx = self.conn.transaction()?;
        for op in &ops {
            tx.execute(
                "INSERT OR IGNORE INTO sync_ops(op_id, device_id, wall_ms, counter, kind, payload)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
                params![
                    op.op_id,
                    op.device_id,
                    op.stamp.wall_ms,
                    op.stamp.counter,
                    op.kind,
                    serde_json::to_string(&op.payload).map_err(json_error)?
                ],
            )?;
        }
        tx.execute("DELETE FROM outbox", [])?;
        tx.commit()?;
        Ok(ops.len())
    }

    pub fn max_server_seq(&self) -> rusqlite::Result<i64> {
        self.conn
            .query_row("SELECT COALESCE(MAX(seq), 0) FROM sync_ops", [], |row| {
                row.get(0)
            })
    }

    pub fn server_operations_since(&self, since_seq: i64) -> rusqlite::Result<Vec<Operation>> {
        let mut stmt = self.conn.prepare(
            "SELECT op_id, device_id, wall_ms, counter, kind, payload
             FROM sync_ops WHERE seq > ?1 ORDER BY seq ASC",
        )?;
        let rows = stmt.query_map(params![since_seq], operation_from_row)?;
        rows.collect()
    }

    /// Apply an incoming operation to the host database exactly once.
    pub fn record_incoming_as_host(&mut self, op: &Operation) -> rusqlite::Result<bool> {
        let exists: bool = self.conn.query_row(
            "SELECT EXISTS(SELECT 1 FROM sync_ops WHERE op_id = ?1)",
            params![op.op_id],
            |row| row.get(0),
        )?;
        if exists {
            return Ok(false);
        }
        self.observe_stamp(&op.stamp)?;
        if self.should_apply_remote(op)? {
            self.apply_operation(op)?;
            if let Some(key) = operation_entity_key(&op.kind, &op.payload) {
                self.remember_entity_version(&key, op)?;
            }
        }
        self.conn.execute(
            "INSERT INTO sync_ops(op_id, device_id, wall_ms, counter, kind, payload)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
            params![
                op.op_id,
                op.device_id,
                op.stamp.wall_ms,
                op.stamp.counter,
                op.kind,
                serde_json::to_string(&op.payload).map_err(json_error)?
            ],
        )?;
        Ok(true)
    }

    /// Apply an operation received by a client exactly once.
    pub fn apply_remote_operation(&mut self, op: &Operation) -> rusqlite::Result<bool> {
        let exists: bool = self.conn.query_row(
            "SELECT EXISTS(SELECT 1 FROM applied_ops WHERE op_id = ?1)",
            params![op.op_id],
            |row| row.get(0),
        )?;
        if exists {
            return Ok(false);
        }
        self.observe_stamp(&op.stamp)?;
        if self.should_apply_remote(op)? {
            self.apply_operation(op)?;
            if let Some(key) = operation_entity_key(&op.kind, &op.payload) {
                self.remember_entity_version(&key, op)?;
            }
        }
        self.conn.execute(
            "INSERT INTO applied_ops(op_id) VALUES (?1)",
            params![op.op_id],
        )?;
        Ok(true)
    }

    fn apply_operation(&mut self, op: &Operation) -> rusqlite::Result<()> {
        match op.kind.as_str() {
            "habit.upsert" => self.apply_habit_upsert(&op.payload),
            "habit.delete" => self.apply_habit_delete(&op.payload),
            "log.set" => self.apply_log_set(&op.payload),
            "log.add" => self.apply_log_add(&op.payload),
            "diary.set" => self.apply_diary_set(&op.payload),
            "diary.delete" => self.apply_diary_delete(&op.payload),
            other => Err(invalid_sync(format!("tipo de operación desconocido: {other}"))),
        }
    }

    fn apply_habit_upsert(&mut self, payload: &Value) -> rusqlite::Result<()> {
        let uuid = payload_str(payload, "id")?;
        let name = payload_str(payload, "name")?;
        let mode = EntryMode::from_db(&payload_str(payload, "entry_mode")?);
        let unit = payload.get("unit").and_then(Value::as_str).unwrap_or("");
        let target = payload.get("target").and_then(Value::as_f64);
        let step = payload.get("step").and_then(Value::as_f64).unwrap_or(1.0);
        let icon = payload.get("icon_key").and_then(Value::as_str).unwrap_or("leaf");
        let color = payload.get("color_key").and_then(Value::as_str).unwrap_or("sage");
        let position = payload.get("position").and_then(Value::as_i64).unwrap_or(0) as i32;
        let archived = payload.get("archived").and_then(Value::as_bool).unwrap_or(false);
        let paused = payload.get("paused").and_then(Value::as_bool).unwrap_or(false);
        let schedule_mask = payload.get("schedule_mask").and_then(Value::as_u64).unwrap_or(0) as u32;
        let weekly_target = payload.get("weekly_target").and_then(Value::as_u64).unwrap_or(0).min(7) as u32;
        let goal_direction = GoalDirection::from_db(
            payload.get("goal_direction").and_then(Value::as_str).unwrap_or("at_least"),
        );
        let existing: Option<i64> = self
            .conn
            .query_row(
                "SELECT id FROM habits WHERE uuid = ?1",
                params![uuid],
                |row| row.get(0),
            )
            .optional()?;
        let history: Vec<HabitChange> = if let Some(value) = payload.get("history") {
            let parsed = serde_json::from_value(value.clone()).unwrap_or_default();
            normalize_habit_history(parsed)
        } else if let Some(id) = existing {
            let previous: String = self.conn.query_row(
                "SELECT history FROM habits WHERE id = ?1",
                params![id],
                |row| row.get(0),
            )?;
            parse_habit_history(&previous)
        } else {
            Vec::new()
        };
        let history_text = serde_json::to_string(&history).map_err(json_error)?;
        if let Some(id) = existing {
            self.conn.execute(
                "UPDATE habits SET name = ?1, entry_mode = ?2, unit = ?3, target = ?4,
                    step = ?5, icon_key = ?6, color_key = ?7, position = ?8, archived = ?9,
                    paused = ?10, schedule_mask = ?11, weekly_target = ?12, goal_direction = ?13, history = ?14
                 WHERE id = ?15",
                params![
                    name,
                    mode.db_name(),
                    unit,
                    target,
                    step,
                    icon,
                    color,
                    position,
                    archived as i64,
                    paused as i64,
                    schedule_mask as i64,
                    weekly_target as i64,
                    goal_direction.as_db(),
                    history_text,
                    id
                ],
            )?;
        } else {
            self.conn.execute(
                "INSERT INTO habits(uuid, name, entry_mode, unit, target, step, icon_key,
                    color_key, position, archived, paused, schedule_mask, weekly_target, goal_direction, history, created_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15, ?16)",
                params![
                    uuid,
                    name,
                    mode.db_name(),
                    unit,
                    target,
                    step,
                    icon,
                    color,
                    position,
                    archived as i64,
                    paused as i64,
                    schedule_mask as i64,
                    weekly_target as i64,
                    goal_direction.as_db(),
                    history_text,
                    Utc::now().to_rfc3339()
                ],
            )?;
        }
        Ok(())
    }

    fn apply_habit_delete(&mut self, payload: &Value) -> rusqlite::Result<()> {
        let uuid = payload_str(payload, "id")?;
        self.conn.execute(
            "DELETE FROM habits WHERE uuid = ?1",
            params![uuid],
        )?;
        Ok(())
    }

    fn habit_id_for_uuid(&self, uuid: &str) -> rusqlite::Result<Option<i64>> {
        self.conn
            .query_row(
                "SELECT id FROM habits WHERE uuid = ?1",
                params![uuid],
                |row| row.get(0),
            )
            .optional()
    }

    fn apply_log_set(&mut self, payload: &Value) -> rusqlite::Result<()> {
        let uuid = payload_str(payload, "habit_id")?;
        let date = payload_str(payload, "date")?;
        let Some(habit_id) = self.habit_id_for_uuid(&uuid)? else {
            return Err(invalid_sync(format!("log.set para hábito desconocido {uuid}")));
        };
        let value = payload.get("value").and_then(Value::as_f64);
        match value {
            Some(value) => {
                // Las operaciones antiguas pueden omitir note/time_minutes/tags:
                // solo una clave presente reemplaza el dato existente.
                let existing: Option<(Option<String>, Option<i64>, String)> = self
                    .conn
                    .query_row(
                        "SELECT note, time_minutes, tags FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                        params![habit_id, date],
                        |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?)),
                    )
                    .optional()?;
                let (existing_note, existing_time, existing_tags) = existing
                    .unwrap_or((None, None, String::new()));
                let note: Option<String> = if payload.get("note").is_some() {
                    clean_log_note(payload.get("note").and_then(Value::as_str))
                } else {
                    clean_log_note(existing_note.as_deref())
                };
                let time_minutes: Option<u32> = if payload.get("time_minutes").is_some() {
                    clean_log_time(payload.get("time_minutes").and_then(Value::as_u64).map(|v| v as u32))
                } else {
                    clean_log_time(existing_time.map(|v| v as u32))
                };
                let tags: Vec<String> = if payload.get("tags").is_some() {
                    clean_log_tags(
                        &payload
                            .get("tags")
                            .and_then(Value::as_array)
                            .map(|items| {
                                items
                                    .iter()
                                    .filter_map(Value::as_str)
                                    .map(str::to_string)
                                    .collect::<Vec<String>>()
                            })
                            .unwrap_or_default(),
                    )
                } else {
                    parse_log_tags(&existing_tags)
                };
                self.conn.execute(
                    "INSERT INTO habit_logs(habit_id, date, value, note, time_minutes, tags, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
                     ON CONFLICT(habit_id, date) DO UPDATE SET value = excluded.value,
                     note = excluded.note, time_minutes = excluded.time_minutes,
                     tags = excluded.tags, updated_at = excluded.updated_at",
                    params![habit_id, date, value, note, time_minutes, tags.join("|"), Utc::now().to_rfc3339()],
                )?;
            }
            None => {
                self.conn.execute(
                    "DELETE FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                    params![habit_id, date],
                )?;
            }
        }
        Ok(())
    }

    fn apply_log_add(&mut self, payload: &Value) -> rusqlite::Result<()> {
        let uuid = payload_str(payload, "habit_id")?;
        let date = payload_str(payload, "date")?;
        let delta = payload.get("delta").and_then(Value::as_f64).unwrap_or(0.0);
        let Some(habit_id) = self.habit_id_for_uuid(&uuid)? else {
            return Err(invalid_sync(format!("log.add para hábito desconocido {uuid}")));
        };
        let current: Option<f64> = self
            .conn
            .query_row(
                "SELECT value FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                params![habit_id, date],
                |row| row.get(0),
            )
            .optional()?;
        let value = current.unwrap_or(0.0) + delta;
        let details: Option<(Option<String>, Option<i64>, String)> = self
            .conn
            .query_row(
                "SELECT note, time_minutes, tags FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                params![habit_id, date],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?)),
            )
            .optional()?;
        let (note, time_minutes, tags) = details.unwrap_or((None, None, String::new()));
        self.conn.execute(
            "INSERT INTO habit_logs(habit_id, date, value, note, time_minutes, tags, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
             ON CONFLICT(habit_id, date) DO UPDATE SET value = excluded.value,
             note = excluded.note, time_minutes = excluded.time_minutes,
             tags = excluded.tags, updated_at = excluded.updated_at",
            params![habit_id, date, value, note, clean_log_time(time_minutes.map(|v| v as u32)), tags, Utc::now().to_rfc3339()],
        )?;
        Ok(())
    }

    fn apply_diary_set(&mut self, payload: &Value) -> rusqlite::Result<()> {
        let date = payload_str(payload, "date")?;
        let body = payload.get("body").and_then(Value::as_str).unwrap_or("").trim();
        if body.is_empty() {
            return self.apply_diary_delete(payload);
        }
        let mut tags: Vec<String> = payload
            .get("tags")
            .and_then(Value::as_array)
            .map(|items| {
                items
                    .iter()
                    .filter_map(Value::as_str)
                    .map(|t| t.trim().trim_start_matches('#').to_lowercase())
                    .filter(|t| !t.is_empty())
                    .collect()
            })
            .unwrap_or_default();
        tags.sort();
        tags.dedup();
        let mut photos: Vec<String> = payload
            .get("photo_ids")
            .and_then(Value::as_array)
            .map(|items| {
                items
                    .iter()
                    .filter_map(Value::as_str)
                    .map(str::to_string)
                    .filter(|p| !p.is_empty())
                    .collect()
            })
            .unwrap_or_default();
        let mut seen_photos = HashSet::new();
        photos.retain(|photo| seen_photos.insert(photo.clone()));
        photos.truncate(MAX_DIARY_PHOTOS);
        self.conn.execute(
            "INSERT INTO diary_entries(date, body, tags, photo_ids, updated_at) VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT(date) DO UPDATE SET body = excluded.body, tags = excluded.tags,
                 photo_ids = excluded.photo_ids, updated_at = excluded.updated_at",
            params![date, body, tags.join("|"), photos.join("|"), Utc::now().to_rfc3339()],
        )?;
        Ok(())
    }

    fn apply_diary_delete(&mut self, payload: &Value) -> rusqlite::Result<()> {
        let date = payload_str(payload, "date")?;
        self.conn
            .execute("DELETE FROM diary_entries WHERE date = ?1", params![date])?;
        Ok(())
    }

    fn any_sync_rows(&self) -> rusqlite::Result<i64> {
        self.conn.query_row(
            "SELECT (SELECT COUNT(*) FROM outbox) + (SELECT COUNT(*) FROM sync_ops)
                    + (SELECT COUNT(*) FROM applied_ops)",
            [],
            |row| row.get(0),
        )
    }

    /// Create a full baseline journal for data that predates operation logging.
    pub fn queue_baseline_operations(&mut self) -> rusqlite::Result<usize> {
        if self.any_sync_rows()? > 0 {
            return Ok(0);
        }
        let state = self.load_state(Utc::now().date_naive())?;
        let mut by_id = HashMap::new();
        for habit in &state.habits {
            by_id.insert(habit.id, habit.uuid.clone());
            self.record_local_operation("habit.upsert", habit_payload(habit))?;
        }
        for (habit_id, logs) in &state.logs {
            let Some(uuid) = by_id.get(habit_id) else { continue };
            for (day, value) in logs {
                let note = state.note_on(*habit_id, *day);
                let mut payload = json!({
                    "habit_id": uuid,
                    "date": day.format("%Y-%m-%d").to_string(),
                    "value": value
                });
                if let Some(note) = note {
                    payload["note"] = json!(note);
                }
                if let Some(minutes) = state.time_on(*habit_id, *day) {
                    payload["time_minutes"] = json!(minutes);
                }
                if let Some(tags) = state.tags_on(*habit_id, *day) {
                    payload["tags"] = json!(tags);
                }
                self.record_local_operation(
                    "log.set",
                    payload,
                )?;
            }
        }
        for (day, entry) in &state.diary {
            self.record_local_operation(
                "diary.set",
                json!({
                    "date": day.format("%Y-%m-%d").to_string(),
                    "body": entry.body,
                    "tags": entry.tags
                }),
            )?;
        }
        Ok(state.habits.len())
    }

    /// Build a portable, self-contained snapshot of the current local data.
    pub fn backup_bundle(&self) -> rusqlite::Result<BackupBundle> {
        let state = self.load_state(Utc::now().date_naive())?;
        let habits: Vec<BackupHabit> = state
            .habits
            .iter()
            .map(|habit| BackupHabit {
                id: habit.uuid.clone(),
                name: habit.name.clone(),
                entry_mode: habit.entry_mode.db_name().to_string(),
                unit: habit.unit.clone(),
                target: habit.target,
                step: habit.step,
                icon_key: habit.icon_key.clone(),
                color_key: habit.color_key.clone(),
                position: habit.position,
                archived: habit.archived,
                paused: habit.paused,
                schedule_mask: habit.schedule_mask,
                weekly_target: habit.weekly_target,
                goal_direction: habit.goal_direction.as_db().to_string(),
                history: habit
                    .history
                    .iter()
                    .map(|entry| BackupHabitChange {
                        changed_on: entry.changed_on.format("%Y-%m-%d").to_string(),
                        schedule_mask: entry.schedule_mask,
                        weekly_target: entry.weekly_target,
                        target: entry.target,
                        goal_direction: entry.goal_direction.as_db().to_string(),
                    })
                    .collect(),
            })
            .collect();
        let uuid_by_id: HashMap<i64, String> = state
            .habits
            .iter()
            .map(|habit| (habit.id, habit.uuid.clone()))
            .collect();
        let mut logs: Vec<BackupLog> = Vec::new();
        for (habit_id, by_day) in &state.logs {
            let Some(uuid) = uuid_by_id.get(habit_id) else { continue };
            for (day, value) in by_day {
                logs.push(BackupLog {
                    habit_id: uuid.clone(),
                    date: day.format("%Y-%m-%d").to_string(),
                    value: *value,
                    note: state.note_on(*habit_id, *day).map(str::to_string),
                    time_minutes: state.time_on(*habit_id, *day),
                    tags: state
                        .tags_on(*habit_id, *day)
                        .map(|tags| tags.to_vec())
                        .unwrap_or_default(),
                });
            }
        }
        logs.sort_by(|a, b| (&a.habit_id, &a.date).cmp(&(&b.habit_id, &b.date)));
        let diary = state
            .diary
            .values()
            .map(|entry| BackupDiary {
                date: entry.date.format("%Y-%m-%d").to_string(),
                body: entry.body.clone(),
                tags: entry.tags.clone(),
                photo_ids: entry.photos.clone(),
            })
            .collect();
        Ok(BackupBundle::new(
            Utc::now().to_rfc3339(),
            habits,
            logs,
            diary,
        ))
    }

    pub fn export_backup_json(&self) -> Result<String, String> {
        let bundle = self.backup_bundle().map_err(|e| e.to_string())?;
        serde_json::to_string_pretty(&bundle).map_err(|e| e.to_string())
    }

    pub fn parse_backup_json(text: &str) -> Result<BackupBundle, String> {
        let bundle: BackupBundle =
            serde_json::from_str(text).map_err(|e| format!("El respaldo no es JSON válido: {e}"))?;
        validate_backup(&bundle)?;
        Ok(bundle)
    }

    /// Replace all local entities with a backup. Pairing metadata is kept, while the
    /// operation log is restarted from a baseline of the imported state.
    pub fn import_backup_replace(
        &mut self,
        bundle: &BackupBundle,
    ) -> Result<ImportSummary, String> {
        validate_backup(bundle)?;
        let tx = self
            .conn
            .transaction()
            .map_err(|e| format!("No se pudo iniciar la importación: {e}"))?;
        for statement in [
            "DELETE FROM habit_logs",
            "DELETE FROM habits",
            "DELETE FROM diary_entries",
            "DELETE FROM applied_ops",
            "DELETE FROM outbox",
            "DELETE FROM sync_ops",
            "DELETE FROM entity_versions",
        ] {
            tx.execute(statement, [])
                .map_err(|e| format!("No se pudo limpiar la tabla anterior: {e}"))?;
        }
        let mut uuid_to_id: HashMap<String, i64> = HashMap::new();
        let now = Utc::now().to_rfc3339();
        for habit in &bundle.habits {
            let history: Vec<HabitChange> = habit
                .history
                .iter()
                .filter_map(|entry| {
                    Some(HabitChange {
                        changed_on: NaiveDate::parse_from_str(&entry.changed_on, "%Y-%m-%d").ok()?,
                        schedule_mask: entry.schedule_mask,
                        weekly_target: entry.weekly_target,
                        target: entry.target,
                        goal_direction: GoalDirection::from_db(&entry.goal_direction),
                    })
                })
                .collect();
            let history = normalize_habit_history(history);
            let history_text = serde_json::to_string(&history)
                .map_err(|e| format!("No se pudo importar el historial de «{}»: {e}", habit.name))?;
            tx.execute(
                "INSERT INTO habits(uuid, name, entry_mode, unit, target, step, icon_key,
                    color_key, position, archived, paused, schedule_mask, weekly_target, goal_direction, history, created_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15, ?16)",
                params![
                    habit.id,
                    habit.name.trim(),
                    habit.entry_mode,
                    habit.unit.trim(),
                    habit.target,
                    habit.step,
                    habit.icon_key,
                    habit.color_key,
                    habit.position,
                    habit.archived as i64,
                    habit.paused as i64,
                    habit.schedule_mask as i64,
                    habit.weekly_target as i64,
                    habit.goal_direction.as_str(),
                    history_text,
                    now
                ],
            )
            .map_err(|e| format!("No se pudo importar el hábito {}: {e}", habit.name))?;
            uuid_to_id.insert(habit.id.clone(), tx.last_insert_rowid());
        }
        let mut log_count = 0usize;
        for log in &bundle.logs {
            let Some(habit_id) = uuid_to_id.get(&log.habit_id) else {
                return Err(format!("Hay un registro para un hábito que no está en la copia: {}", log.habit_id));
            };
            let note = clean_log_note(log.note.as_deref());
            let time_minutes = clean_log_time(log.time_minutes);
            let tags = clean_log_tags(&log.tags);
            tx.execute(
                "INSERT INTO habit_logs(habit_id, date, value, note, time_minutes, tags, updated_at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)
                 ON CONFLICT(habit_id, date) DO UPDATE SET value = excluded.value,
                 note = excluded.note, time_minutes = excluded.time_minutes,
                 tags = excluded.tags, updated_at = excluded.updated_at",
                params![habit_id, log.date, log.value, note.as_deref(), time_minutes, tags.join("|"), now],
            )
            .map_err(|e| format!("No se pudo importar el registro {}: {e}", log.date))?;
            log_count += 1;
        }
        let mut diary_count = 0usize;
        for entry in &bundle.diary {
            let body = entry.body.trim();
            if body.is_empty() {
                continue;
            }
            let mut tags: Vec<String> = entry
                .tags
                .iter()
                .map(|tag| tag.trim().trim_start_matches('#').to_lowercase())
                .filter(|tag| !tag.is_empty())
                .collect();
            tags.sort();
            tags.dedup();
            let mut photos: Vec<String> = entry
                .photo_ids
                .iter()
                .filter(|p| !p.trim().is_empty())
                .cloned()
                .collect();
            photos.dedup();
            tx.execute(
                "INSERT INTO diary_entries(date, body, tags, photo_ids, updated_at) VALUES (?1, ?2, ?3, ?4, ?5)
                 ON CONFLICT(date) DO UPDATE SET body = excluded.body, tags = excluded.tags,
                     photo_ids = excluded.photo_ids, updated_at = excluded.updated_at",
                params![entry.date, body, tags.join("|"), photos.join("|"), now],
            )
            .map_err(|e| format!("No se pudo importar la entrada de diario {}: {e}", entry.date))?;
            diary_count += 1;
        }
        tx.commit()
            .map_err(|e| format!("No se pudo cerrar la importación: {e}"))?;
        self.queue_baseline_operations()
            .map_err(|e| format!("La importación se guardó, pero no se pudo regenerar la cola de sincronización: {e}"))?;
        Ok(ImportSummary {
            habits: bundle.habits.len(),
            logs: log_count,
            diary: diary_count,
            photos: bundle.photos.len(),
        })
    }

    pub fn load_state(&self, today: NaiveDate) -> rusqlite::Result<AppState> {
        let mut habits = Vec::new();
        {
            let mut stmt = self.conn.prepare(
                "SELECT id, uuid, name, entry_mode, unit, target, step, icon_key, color_key, position, archived, paused, schedule_mask, weekly_target, goal_direction, history
                 FROM habits ORDER BY position ASC, id ASC",
            )?;
            let rows = stmt.query_map([], |row| {
                let history_text: String = row.get(15)?;
                Ok(Habit {
                    id: row.get(0)?,
                    uuid: row.get(1)?,
                    name: row.get(2)?,
                    entry_mode: EntryMode::from_db(&row.get::<_, String>(3)?),
                    unit: row.get(4)?,
                    target: row.get(5)?,
                    step: row.get(6)?,
                    icon_key: row.get(7)?,
                    color_key: row.get(8)?,
                    position: row.get(9)?,
                    archived: row.get::<_, i64>(10)? == 1,
                    paused: row.get::<_, i64>(11)? == 1,
                    schedule_mask: row.get::<_, i64>(12)? as u32,
                    weekly_target: row.get::<_, i64>(13)? as u32,
                    goal_direction: GoalDirection::from_db(&row.get::<_, String>(14)?),
                    history: parse_habit_history(&history_text),
                })
            })?;
            for row in rows {
                habits.push(row?);
            }
        }

        let mut logs: HashMap<i64, BTreeMap<NaiveDate, f64>> = HashMap::new();
        let mut log_notes: HashMap<i64, BTreeMap<NaiveDate, String>> = HashMap::new();
        let mut log_times: HashMap<i64, BTreeMap<NaiveDate, u32>> = HashMap::new();
        let mut log_tags: HashMap<i64, BTreeMap<NaiveDate, Vec<String>>> = HashMap::new();
        {
            let mut stmt = self
                .conn
                .prepare("SELECT habit_id, date, value, note, time_minutes, tags FROM habit_logs ORDER BY date ASC")?;
            let rows = stmt.query_map([], |row| {
                Ok((
                    row.get::<_, i64>(0)?,
                    row.get::<_, String>(1)?,
                    row.get::<_, f64>(2)?,
                    row.get::<_, Option<String>>(3)?,
                    row.get::<_, Option<i64>>(4)?,
                    row.get::<_, String>(5)?,
                ))
            })?;
            for row in rows {
                let (habit_id, date, value, note, time_minutes, raw_tags) = row?;
                let Ok(day) = NaiveDate::parse_from_str(&date, "%Y-%m-%d") else {
                    continue;
                };
                logs.entry(habit_id).or_default().insert(day, value);
                if let Some(note) = note.map(|value| value.trim().to_string()).filter(|value| !value.is_empty()) {
                    log_notes.entry(habit_id).or_default().insert(day, note);
                }
                if let Some(minutes) = clean_log_time(time_minutes.map(|v| v as u32)) {
                    log_times.entry(habit_id).or_default().insert(day, minutes);
                }
                let tags = parse_log_tags(&raw_tags);
                if !tags.is_empty() {
                    log_tags.entry(habit_id).or_default().insert(day, tags);
                }
            }
        }

        let mut diary = BTreeMap::new();
        {
            let mut stmt = self
                .conn
                .prepare("SELECT date, body, tags, photo_ids FROM diary_entries ORDER BY date ASC")?;
            let rows = stmt.query_map([], |row| {
                Ok((
                    row.get::<_, String>(0)?,
                    row.get::<_, String>(1)?,
                    row.get::<_, String>(2)?,
                    row.get::<_, String>(3)?,
                ))
            })?;
            for row in rows {
                let (date, body, raw_tags, raw_photos) = row?;
                let Ok(day) = NaiveDate::parse_from_str(&date, "%Y-%m-%d") else {
                    continue;
                };
                let tags = raw_tags
                    .split('|')
                    .map(str::trim)
                    .filter(|t| !t.is_empty())
                    .map(str::to_string)
                    .collect();
                let photos = raw_photos
                    .split('|')
                    .map(str::trim)
                    .filter(|p| !p.is_empty())
                    .map(str::to_string)
                    .collect();
                diary.insert(day, DiaryEntry { date: day, body, tags, photos });
            }
        }

        Ok(AppState {
            habits,
            logs,
            log_notes,
            log_times,
            log_tags,
            diary,
            today,
        })
    }

    pub fn ensure_demo_data(&mut self, today: NaiveDate) -> rusqlite::Result<()> {
        let seeded: Option<String> = self
            .conn
            .query_row(
                "SELECT value FROM meta WHERE key = 'demo_seeded'",
                [],
                |row| row.get(0),
            )
            .optional()?;
        let habit_count: i64 = self
            .conn
            .query_row("SELECT COUNT(*) FROM habits", [], |row| row.get(0))?;
        if seeded.is_none() && habit_count == 0 {
            self.seed_demo(today)?;
        }
        if self.any_sync_rows()? == 0 {
            self.queue_baseline_operations()?;
        }
        Ok(())
    }

    pub fn reset_demo(&mut self, today: NaiveDate) -> rusqlite::Result<()> {
        let tx = self.conn.transaction()?;
        tx.execute("DELETE FROM habit_logs", [])?;
        tx.execute("DELETE FROM habits", [])?;
        tx.execute("DELETE FROM diary_entries", [])?;
        tx.execute("DELETE FROM meta", [])?;
        tx.execute("DELETE FROM outbox", [])?;
        tx.execute("DELETE FROM sync_ops", [])?;
        tx.execute("DELETE FROM applied_ops", [])?;
        tx.execute("DELETE FROM entity_versions", [])?;
        tx.commit()?;
        self.seed_demo(today)?;
        self.queue_baseline_operations()?;
        Ok(())
    }

    /// Fija el valor diario de un hábito o lo borra con `None`.
    /// Se usa tanto para marcar Sí/No como para deshacer el último registro.
    pub fn set_log_value(&mut self, habit_id: i64, day: NaiveDate, value: Option<f64>) -> rusqlite::Result<()> {
        let uuid: Option<String> = self
            .conn
            .query_row(
                "SELECT uuid FROM habits WHERE id = ?1",
                params![habit_id],
                |row| row.get(0),
            )
            .optional()?;
        let Some(uuid) = uuid else {
            return Err(invalid_sync(format!("no existe el hábito local {habit_id}")));
        };
        let date = day.format("%Y-%m-%d").to_string();
        match value {
            Some(value) => self.set_value(habit_id, day, value)?,
            None => {
                self.conn.execute(
                    "DELETE FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                    params![habit_id, date],
                )?;
            }
        }
        self.record_local_operation(
            "log.set",
            json!({
                "habit_id": uuid,
                "date": date,
                "value": value.map(|v| json!(v)).unwrap_or(Value::Null)
            }),
        )?;
        Ok(())
    }

    /// Guarda o quita la nota de un registro existente. Si el día aún no
    /// tiene valor no crea un registro vacío: sencillamente no hay nada que anotar.
    pub fn set_log_note(
        &mut self,
        habit_id: i64,
        day: NaiveDate,
        note: Option<&str>,
    ) -> rusqlite::Result<()> {
        let date = day.format("%Y-%m-%d").to_string();
        let existing: Option<(Option<i64>, String)> = self
            .conn
            .query_row(
                "SELECT time_minutes, tags FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                params![habit_id, date],
                |row| Ok((row.get(0)?, row.get(1)?)),
            )
            .optional()?;
        let Some((time_minutes, raw_tags)) = existing else { return Ok(()); };
        let tags = parse_log_tags(&raw_tags);
        self.set_log_details(
            habit_id,
            day,
            note,
            time_minutes.map(|v| v as u32),
            &tags,
        )
    }

    /// Sustituye a la vez la nota, la hora (minutos desde medianoche) y las
    /// etiquetas de un registro existente. Emite `log.set` con los tres campos.
    pub fn set_log_details(
        &mut self,
        habit_id: i64,
        day: NaiveDate,
        note: Option<&str>,
        time_minutes: Option<u32>,
        tags: &[String],
    ) -> rusqlite::Result<()> {
        let uuid: Option<String> = self
            .conn
            .query_row(
                "SELECT uuid FROM habits WHERE id = ?1",
                params![habit_id],
                |row| row.get(0),
            )
            .optional()?;
        let Some(uuid) = uuid else {
            return Err(invalid_sync(format!("no existe el hábito local {habit_id}")));
        };
        let date = day.format("%Y-%m-%d").to_string();
        let value: Option<f64> = self
            .conn
            .query_row(
                "SELECT value FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                params![habit_id, date],
                |row| row.get(0),
            )
            .optional()?;
        let Some(value) = value else { return Ok(()); };
        let note = clean_log_note(note);
        let time_minutes = clean_log_time(time_minutes);
        let tags = clean_log_tags(tags);
        self.conn.execute(
            "UPDATE habit_logs SET note = ?1, time_minutes = ?2, tags = ?3, updated_at = ?4
             WHERE habit_id = ?5 AND date = ?6",
            params![note.as_deref(), time_minutes, tags.join("|"), Utc::now().to_rfc3339(), habit_id, date],
        )?;
        self.record_local_operation(
            "log.set",
            json!({
                "habit_id": uuid,
                "date": date,
                "value": value,
                "note": note.as_deref().map(|v| json!(v)).unwrap_or(Value::Null),
                "time_minutes": time_minutes.map(|v| json!(v)).unwrap_or(Value::Null),
                "tags": tags
            }),
        )?;
        Ok(())
    }

    pub fn set_check(&mut self, habit_id: i64, day: NaiveDate, done: bool) -> rusqlite::Result<()> {
        self.set_log_value(habit_id, day, done.then_some(1.0))
    }

    pub fn add_step(&mut self, habit: &Habit, day: NaiveDate) -> rusqlite::Result<()> {
        let current: Option<f64> = self
            .conn
            .query_row(
                "SELECT value FROM habit_logs WHERE habit_id = ?1 AND date = ?2",
                params![habit.id, day.format("%Y-%m-%d").to_string()],
                |row| row.get(0),
            )
            .optional()?;
        self.set_value(habit.id, day, current.unwrap_or(0.0) + habit.step)?;
        self.record_local_operation(
            "log.add",
            json!({
                "habit_id": habit.uuid,
                "date": day.format("%Y-%m-%d").to_string(),
                "delta": habit.step
            }),
        )?;
        Ok(())
    }

    pub fn add_habit(
        &mut self,
        name: &str,
        entry_mode: EntryMode,
        unit: &str,
        target: Option<f64>,
        step: f64,
        icon_key: &str,
        color_key: &str,
    ) -> rusqlite::Result<i64> {
        self.add_habit_with_schedule(
            name,
            entry_mode,
            unit,
            target,
            step,
            icon_key,
            color_key,
            0,
            0,
            GoalDirection::AtLeast,
        )
    }

    pub fn add_habit_with_schedule(
        &mut self,
        name: &str,
        entry_mode: EntryMode,
        unit: &str,
        target: Option<f64>,
        step: f64,
        icon_key: &str,
        color_key: &str,
        schedule_mask: u32,
        weekly_target: u32,
        goal_direction: GoalDirection,
    ) -> rusqlite::Result<i64> {
        let clean_mask = if schedule_mask & 0x7f == 0x7f {
            0
        } else {
            schedule_mask & 0x7f
        };
        let next_position: i32 = self.conn.query_row(
            "SELECT COALESCE(MAX(position), -1) + 1 FROM habits",
            [],
            |row| row.get(0),
        )?;
        let uuid = Uuid::new_v4().to_string();
        let weekly_target = weekly_target.min(7);
        self.conn.execute(
            "INSERT INTO habits(uuid, name, entry_mode, unit, target, step, icon_key, color_key, position, archived, schedule_mask, weekly_target, goal_direction, history, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, 0, ?10, ?11, ?12, '[]', ?13)",
            params![
                uuid,
                name.trim(),
                entry_mode.db_name(),
                unit.trim(),
                target,
                step,
                icon_key,
                color_key,
                next_position,
                clean_mask as i64,
                weekly_target as i64,
                goal_direction.as_db(),
                Utc::now().to_rfc3339()
            ],
        )?;
        let id = self.conn.last_insert_rowid();
        self.record_local_operation(
            "habit.upsert",
            json!({
                "id": uuid,
                "name": name.trim(),
                "entry_mode": entry_mode.db_name(),
                "unit": unit.trim(),
                "target": target,
                "step": step,
                "icon_key": icon_key,
                "color_key": color_key,
                "position": next_position,
                "archived": false
                ,"paused": false
                ,"schedule_mask": clean_mask
                ,"weekly_target": weekly_target
                ,"goal_direction": goal_direction.as_db()
                ,"history": []
            }),
        )?;
        Ok(id)
    }

    pub fn update_habit(
        &mut self,
        habit_id: i64,
        name: &str,
        entry_mode: EntryMode,
        unit: &str,
        target: Option<f64>,
        step: f64,
        icon_key: &str,
        color_key: &str,
    ) -> rusqlite::Result<()> {
        let current = self
            .load_state(Utc::now().date_naive())?
            .habits
            .into_iter()
            .find(|habit| habit.id == habit_id)
            .ok_or_else(|| invalid_sync(format!("no existe el hábito local {habit_id}")))?;
        if name.trim().is_empty() {
            return Err(invalid_sync("el hábito necesita un nombre"));
        }
        let target_changed = current.target != target;
        let mut updated = Habit {
            name: name.trim().to_string(),
            entry_mode,
            unit: unit.trim().to_string(),
            target,
            step,
            icon_key: icon_key.to_string(),
            color_key: color_key.to_string(),
            ..current
        };
        if target_changed {
            updated.record_history_change(Utc::now().date_naive());
        }
        let history_text = serde_json::to_string(&updated.history).map_err(json_error)?;
        self.conn.execute(
            "UPDATE habits SET name = ?1, entry_mode = ?2, unit = ?3, target = ?4,
                step = ?5, icon_key = ?6, color_key = ?7, history = ?8 WHERE id = ?9",
            params![
                name.trim(),
                entry_mode.db_name(),
                unit.trim(),
                target,
                step,
                icon_key,
                color_key,
                history_text,
                habit_id
            ],
        )?;
        self.record_local_operation("habit.upsert", habit_payload(&updated))?;
        Ok(())
    }

    pub fn set_habit_archived(&mut self, habit_id: i64, archived: bool) -> rusqlite::Result<()> {
        let current = self
            .load_state(Utc::now().date_naive())?
            .habits
            .into_iter()
            .find(|habit| habit.id == habit_id)
            .ok_or_else(|| invalid_sync(format!("no existe el hábito local {habit_id}")))?;
        self.conn.execute(
            "UPDATE habits SET archived = ?1 WHERE id = ?2",
            params![archived as i64, habit_id],
        )?;
        let updated = Habit { archived, ..current };
        self.record_local_operation("habit.upsert", habit_payload(&updated))?;
        Ok(())
    }

    pub fn set_habit_paused(&mut self, habit_id: i64, paused: bool) -> rusqlite::Result<()> {
        let current = self
            .load_state(Utc::now().date_naive())?
            .habits
            .into_iter()
            .find(|habit| habit.id == habit_id)
            .ok_or_else(|| invalid_sync(format!("no existe el hábito local {habit_id}")))?;
        self.conn.execute(
            "UPDATE habits SET paused = ?1 WHERE id = ?2",
            params![paused as i64, habit_id],
        )?;
        let updated = Habit { paused, ..current };
        self.record_local_operation("habit.upsert", habit_payload(&updated))?;
        Ok(())
    }

    pub fn set_habit_schedule_mask(&mut self, habit_id: i64, schedule_mask: u32) -> rusqlite::Result<()> {
        let current = self
            .load_state(Utc::now().date_naive())?
            .habits
            .into_iter()
            .find(|habit| habit.id == habit_id)
            .ok_or_else(|| invalid_sync(format!("no existe el hábito local {habit_id}")))?;
        let clean_mask = if schedule_mask & 0x7f == 0x7f {
            0
        } else {
            schedule_mask & 0x7f
        };
        if current.schedule_mask == clean_mask {
            return Ok(());
        }
        let mut updated = Habit { schedule_mask: clean_mask, ..current };
        updated.record_history_change(Utc::now().date_naive());
        let history_text = serde_json::to_string(&updated.history).map_err(json_error)?;
        self.conn.execute(
            "UPDATE habits SET schedule_mask = ?1, history = ?2 WHERE id = ?3",
            params![clean_mask as i64, history_text, habit_id],
        )?;
        self.record_local_operation("habit.upsert", habit_payload(&updated))?;
        Ok(())
    }

    pub fn set_habit_goal_direction(
        &mut self,
        habit_id: i64,
        goal_direction: GoalDirection,
    ) -> rusqlite::Result<()> {
        let current = self
            .load_state(Utc::now().date_naive())?
            .habits
            .into_iter()
            .find(|habit| habit.id == habit_id)
            .ok_or_else(|| invalid_sync(format!("no existe el hábito local {habit_id}")))?;
        if current.goal_direction == goal_direction {
            return Ok(());
        }
        let mut updated = Habit { goal_direction, ..current };
        updated.record_history_change(Utc::now().date_naive());
        let history_text = serde_json::to_string(&updated.history).map_err(json_error)?;
        self.conn.execute(
            "UPDATE habits SET goal_direction = ?1, history = ?2 WHERE id = ?3",
            params![goal_direction.as_db(), history_text, habit_id],
        )?;
        self.record_local_operation("habit.upsert", habit_payload(&updated))?;
        Ok(())
    }

    pub fn set_habit_weekly_target(
        &mut self,
        habit_id: i64,
        weekly_target: u32,
    ) -> rusqlite::Result<()> {
        let current = self
            .load_state(Utc::now().date_naive())?
            .habits
            .into_iter()
            .find(|habit| habit.id == habit_id)
            .ok_or_else(|| invalid_sync(format!("no existe el hábito local {habit_id}")))?;
        let clean = weekly_target.min(7);
        if current.weekly_target == clean {
            return Ok(());
        }
        let mut updated = Habit { weekly_target: clean, ..current };
        updated.record_history_change(Utc::now().date_naive());
        let history_text = serde_json::to_string(&updated.history).map_err(json_error)?;
        self.conn.execute(
            "UPDATE habits SET weekly_target = ?1, history = ?2 WHERE id = ?3",
            params![clean as i64, history_text, habit_id],
        )?;
        self.record_local_operation("habit.upsert", habit_payload(&updated))?;
        Ok(())
    }

    pub fn move_habit(&mut self, habit_id: i64, delta: i32) -> rusqlite::Result<bool> {
        let state = self.load_state(Utc::now().date_naive())?;
        let active: Vec<_> = state
            .habits
            .into_iter()
            .filter(|habit| !habit.archived && !habit.paused)
            .collect();
        let Some(index) = active.iter().position(|habit| habit.id == habit_id) else {
            return Err(invalid_sync(format!("no existe el hábito local {habit_id}")));
        };
        let target = index as i32 + delta;
        if delta == 0 || target < 0 || target >= active.len() as i32 {
            return Ok(false);
        }
        let current = &active[index];
        let other = &active[target as usize];
        if current.position == other.position {
            return Ok(false);
        }
        self.conn.execute(
            "UPDATE habits SET position = ?1 WHERE id = ?2",
            params![other.position, current.id],
        )?;
        self.conn.execute(
            "UPDATE habits SET position = ?1 WHERE id = ?2",
            params![current.position, other.id],
        )?;
        let moved_current = Habit {
            position: other.position,
            ..current.clone()
        };
        let moved_other = Habit {
            position: current.position,
            ..other.clone()
        };
        self.record_local_operation("habit.upsert", habit_payload(&moved_current))?;
        self.record_local_operation("habit.upsert", habit_payload(&moved_other))?;
        Ok(true)
    }

    pub fn delete_habit(&mut self, habit_id: i64) -> rusqlite::Result<()> {
        let uuid: Option<String> = self
            .conn
            .query_row(
                "SELECT uuid FROM habits WHERE id = ?1",
                params![habit_id],
                |row| row.get(0),
            )
            .optional()?;
        let Some(uuid) = uuid else {
            return Err(invalid_sync(format!("no existe el hábito local {habit_id}")));
        };
        self.conn.execute(
            "DELETE FROM habits WHERE id = ?1",
            params![habit_id],
        )?;
        self.record_local_operation("habit.delete", json!({ "id": uuid }))?;
        Ok(())
    }

    pub fn save_diary(
        &mut self,
        day: NaiveDate,
        body: &str,
        tags: &[String],
    ) -> rusqlite::Result<()> {
        let clean = body.trim();
        let date = day.format("%Y-%m-%d").to_string();
        if clean.is_empty() {
            self.conn.execute(
                "DELETE FROM diary_entries WHERE date = ?1",
                params![date],
            )?;
            self.record_local_operation(
                "diary.delete",
                json!({ "date": date }),
            )?;
            return Ok(());
        }
        let existing_photos: Option<String> = self
            .conn
            .query_row(
                "SELECT photo_ids FROM diary_entries WHERE date = ?1",
                params![date],
                |row| row.get(0),
            )
            .optional()?;
        let photo_ids: Vec<String> = existing_photos
            .unwrap_or_default()
            .split('|')
            .map(str::trim)
            .filter(|p| !p.is_empty())
            .map(str::to_string)
            .collect();
        let mut clean_tags: Vec<String> = tags
            .iter()
            .map(|t| t.trim().trim_start_matches('#').to_lowercase())
            .filter(|t| !t.is_empty())
            .collect();
        clean_tags.sort();
        clean_tags.dedup();
        self.conn.execute(
            "INSERT INTO diary_entries(date, body, tags, photo_ids, updated_at) VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT(date) DO UPDATE SET body = excluded.body, tags = excluded.tags,
                 photo_ids = excluded.photo_ids, updated_at = excluded.updated_at",
            params![
                date,
                clean,
                clean_tags.join("|"),
                photo_ids.join("|"),
                Utc::now().to_rfc3339()
            ],
        )?;
        self.record_local_operation(
            "diary.set",
            json!({
                "date": date,
                "body": clean,
                "tags": clean_tags,
                "photo_ids": photo_ids
            }),
        )?;
        Ok(())
    }

    fn set_value(&mut self, habit_id: i64, day: NaiveDate, value: f64) -> rusqlite::Result<()> {
        self.conn.execute(
            "INSERT INTO habit_logs(habit_id, date, value, updated_at) VALUES (?1, ?2, ?3, ?4)
             ON CONFLICT(habit_id, date) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at",
            params![
                habit_id,
                day.format("%Y-%m-%d").to_string(),
                value,
                Utc::now().to_rfc3339()
            ],
        )?;
        Ok(())
    }

    fn seed_demo(&mut self, today: NaiveDate) -> rusqlite::Result<()> {
        let tx = self.conn.transaction()?;
        let now = Utc::now().to_rfc3339();
        let insert_habit = |uuid: &str,
                                name: &str,
                                mode: EntryMode,
                                unit: &str,
                                target: Option<f64>,
                                step: f64,
                                icon: &str,
                                color: &str,
                                position: i32|
         -> rusqlite::Result<i64> {
            tx.execute(
                "INSERT INTO habits(uuid, name, entry_mode, unit, target, step, icon_key, color_key, position, archived, created_at)
                 VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, 0, ?10)",
                params![uuid, name, mode.db_name(), unit, target, step, icon, color, position, now],
            )?;
            Ok(tx.last_insert_rowid())
        };

        let read_id = insert_habit("00000000-0000-4000-8000-000000000001", "Leer 20 minutos", EntryMode::Duration, "min", Some(20.0), 5.0, "book", "peach", 0)?;
        let water_id = insert_habit("00000000-0000-4000-8000-000000000002", "Beber agua", EntryMode::Quantity, "vasos", Some(8.0), 1.0, "drop", "sky", 1)?;
        let walk_id = insert_habit("00000000-0000-4000-8000-000000000003", "Caminar al aire libre", EntryMode::Check, "", None, 1.0, "walk", "sage", 2)?;
        let sleep_id = insert_habit("00000000-0000-4000-8000-000000000004", "Dormir a tiempo", EntryMode::Check, "", None, 1.0, "moon", "lilac", 3)?;
        let meditate_id = insert_habit("00000000-0000-4000-8000-000000000005", "Meditar 5 minutos", EntryMode::Duration, "min", Some(5.0), 5.0, "leaf", "gold", 4)?;
        let journal_id = insert_habit("00000000-0000-4000-8000-000000000006", "Escribir en el diario", EntryMode::Check, "", None, 1.0, "pen", "rose", 5)?;

        for offset in (0..=59).rev() {
            let day = today - chrono::Duration::days(offset);
            let key = day.format("%Y-%m-%d").to_string();
            if offset == 0 {
                put_log(&tx, read_id, &key, 20.0, &now)?;
                put_log(&tx, water_id, &key, 6.0, &now)?;
                put_log(&tx, sleep_id, &key, 1.0, &now)?;
                put_log(&tx, meditate_id, &key, 5.0, &now)?;
                put_log(&tx, journal_id, &key, 1.0, &now)?;
                continue;
            }
            let mut rng = Lcg::new((day.num_days_from_ce() as u64 * 811 + 19) as u32);
            let read_roll = rng.next_f64();
            let water_roll = rng.next_f64();
            let water_cups = rng.range_i32(4, 10);
            let walk_roll = rng.next_f64();
            let sleep_roll = rng.next_f64();
            let meditate_roll = rng.next_f64();
            let journal_roll = rng.next_f64();
            if read_roll < 0.86 {
                put_log(&tx, read_id, &key, 20.0, &now)?;
            } else if read_roll < 0.94 {
                put_log(&tx, read_id, &key, 10.0, &now)?;
            }
            if water_roll > 0.04 {
                put_log(&tx, water_id, &key, water_cups as f64, &now)?;
            }
            if walk_roll < 0.76 {
                put_log(&tx, walk_id, &key, 1.0, &now)?;
            }
            if sleep_roll < 0.87 {
                put_log(&tx, sleep_id, &key, 1.0, &now)?;
            }
            if meditate_roll < 0.78 {
                put_log(&tx, meditate_id, &key, 5.0, &now)?;
            }
            if journal_roll < 0.68 {
                put_log(&tx, journal_id, &key, 1.0, &now)?;
            }
        }

        let entries = [
            (
                today,
                "La tarde olía a tierra mojada y, por primera vez en semanas, no tuve prisa por llegar a casa.",
                "calma|caminar|familia",
            ),
            (
                today - chrono::Duration::days(1),
                "Una caminata al atardecer. El cielo se puso naranja y me quedé un rato más de lo previsto.",
                "caminar|cielo",
            ),
            (
                today - chrono::Duration::days(2),
                "Domingo sin prisa: desayuno largo, una lectura corta y la ventana abierta.",
                "calma|domingo",
            ),
            (
                today - chrono::Duration::days(7),
                "Primera semana del cuaderno. Me gusta ver los días juntos en una misma página.",
                "astronium|comienzo",
            ),
        ];
        for (day, body, tags) in entries {
            tx.execute(
                "INSERT OR REPLACE INTO diary_entries(date, body, tags, updated_at) VALUES (?1, ?2, ?3, ?4)",
                params![day.format("%Y-%m-%d").to_string(), body, tags, now],
            )?;
        }
        tx.execute(
            "INSERT OR REPLACE INTO meta(key, value) VALUES ('demo_seeded', ?1)",
            params![now],
        )?;
        tx.commit()
    }

    pub fn set_diary_photos(
        &mut self,
        day: NaiveDate,
        photos: &[String],
    ) -> rusqlite::Result<()> {
        let state = self.load_state(Utc::now().date_naive())?;
        let Some(entry) = state.diary.get(&day) else {
            return Err(invalid_sync("primero escribe una página con texto para añadirle fotos"));
        };
        let mut clean: Vec<String> = Vec::new();
        for hash in photos {
            let hash = hash.trim();
            if !hash.is_empty() && !clean.iter().any(|existing| existing == hash) {
                clean.push(hash.to_string());
            }
        }
        if clean.len() > MAX_DIARY_PHOTOS {
            return Err(invalid_sync("una página puede llevar hasta tres fotos"));
        }
        let date = day.format("%Y-%m-%d").to_string();
        self.conn.execute(
            "UPDATE diary_entries SET photo_ids = ?1, updated_at = ?2 WHERE date = ?3",
            params![clean.join("|"), Utc::now().to_rfc3339(), date],
        )?;
        self.record_local_operation(
            "diary.set",
            json!({
                "date": date,
                "body": entry.body,
                "tags": entry.tags,
                "photo_ids": clean
            }),
        )?;
        Ok(())
    }

    pub fn add_diary_photo(&mut self, day: NaiveDate, hash: &str) -> rusqlite::Result<()> {
        let state = self.load_state(Utc::now().date_naive())?;
        let Some(entry) = state.diary.get(&day) else {
            return Err(invalid_sync("primero escribe una página con texto para añadirle fotos"));
        };
        let mut photos = entry.photos.clone();
        if !photos.iter().any(|existing| existing == hash) {
            photos.push(hash.to_string());
        }
        self.set_diary_photos(day, &photos)
    }

    pub fn remove_diary_photo(&mut self, day: NaiveDate, hash: &str) -> rusqlite::Result<()> {
        let state = self.load_state(Utc::now().date_naive())?;
        let Some(entry) = state.diary.get(&day) else {
            return Ok(());
        };
        let photos: Vec<String> = entry
            .photos
            .iter()
            .filter(|existing| existing.as_str() != hash)
            .cloned()
            .collect();
        self.set_diary_photos(day, &photos)
    }
}

fn put_log(
    tx: &rusqlite::Transaction<'_>,
    habit_id: i64,
    day: &str,
    value: f64,
    now: &str,
) -> rusqlite::Result<()> {
    tx.execute(
        "INSERT OR REPLACE INTO habit_logs(habit_id, date, value, updated_at) VALUES (?1, ?2, ?3, ?4)",
        params![habit_id, day, value, now],
    )?;
    Ok(())
}

fn ensure_uuid_column(conn: &Connection) -> rusqlite::Result<()> {
    let has_uuid = {
        let mut stmt = conn.prepare("PRAGMA table_info(habits)")?;
        let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
        let mut found = false;
        for name in rows {
            if name? == "uuid" {
                found = true;
                break;
            }
        }
        found
    };
    if !has_uuid {
        conn.execute("ALTER TABLE habits ADD COLUMN uuid TEXT", [])?;
    }
    let missing: Vec<i64> = {
        let mut stmt = conn.prepare("SELECT id FROM habits WHERE uuid IS NULL OR uuid = ''")?;
        let rows = stmt.query_map([], |row| row.get::<_, i64>(0))?;
        rows.collect::<rusqlite::Result<Vec<_>>>()?
    };
    for id in missing {
        conn.execute(
            "UPDATE habits SET uuid = ?1 WHERE id = ?2",
            params![Uuid::new_v4().to_string(), id],
        )?;
    }
    conn.execute(
        "CREATE UNIQUE INDEX IF NOT EXISTS habits_uuid_idx ON habits(uuid)",
        [],
    )?;
    Ok(())
}

fn ensure_diary_photo_column(conn: &Connection) -> rusqlite::Result<()> {
    let mut stmt = conn.prepare("PRAGMA table_info(diary_entries)")?;
    let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
    let mut found = false;
    for name in rows {
        if name? == "photo_ids" {
            found = true;
            break;
        }
    }
    drop(stmt);
    if !found {
        conn.execute(
            "ALTER TABLE diary_entries ADD COLUMN photo_ids TEXT NOT NULL DEFAULT ''",
            [],
        )?;
    }
    Ok(())
}

fn ensure_habit_pause_column(conn: &Connection) -> rusqlite::Result<()> {
    let mut stmt = conn.prepare("PRAGMA table_info(habits)")?;
    let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
    let mut found = false;
    for name in rows {
        if name? == "paused" {
            found = true;
            break;
        }
    }
    drop(stmt);
    if !found {
        conn.execute(
            "ALTER TABLE habits ADD COLUMN paused INTEGER NOT NULL DEFAULT 0",
            [],
        )?;
    }
    Ok(())
}

fn ensure_habit_schedule_column(conn: &Connection) -> rusqlite::Result<()> {
    let mut stmt = conn.prepare("PRAGMA table_info(habits)")?;
    let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
    let mut found = false;
    for name in rows {
        if name? == "schedule_mask" {
            found = true;
            break;
        }
    }
    drop(stmt);
    if !found {
        conn.execute(
            "ALTER TABLE habits ADD COLUMN schedule_mask INTEGER NOT NULL DEFAULT 0",
            [],
        )?;
    }
    Ok(())
}

fn ensure_habit_weekly_column(conn: &Connection) -> rusqlite::Result<()> {
    let mut stmt = conn.prepare("PRAGMA table_info(habits)")?;
    let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
    let mut found = false;
    for name in rows {
        if name? == "weekly_target" {
            found = true;
            break;
        }
    }
    drop(stmt);
    if !found {
        conn.execute(
            "ALTER TABLE habits ADD COLUMN weekly_target INTEGER NOT NULL DEFAULT 0",
            [],
        )?;
    }
    Ok(())
}

fn ensure_habit_direction_column(conn: &Connection) -> rusqlite::Result<()> {
    let mut stmt = conn.prepare("PRAGMA table_info(habits)")?;
    let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
    let mut found = false;
    for name in rows {
        if name? == "goal_direction" {
            found = true;
            break;
        }
    }
    drop(stmt);
    if !found {
        conn.execute(
            "ALTER TABLE habits ADD COLUMN goal_direction TEXT NOT NULL DEFAULT 'at_least'",
            [],
        )?;
    }
    Ok(())
}

fn ensure_habit_history_column(conn: &Connection) -> rusqlite::Result<()> {
    let mut stmt = conn.prepare("PRAGMA table_info(habits)")?;
    let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
    let mut found = false;
    for name in rows {
        if name? == "history" {
            found = true;
            break;
        }
    }
    drop(stmt);
    if !found {
        conn.execute(
            "ALTER TABLE habits ADD COLUMN history TEXT NOT NULL DEFAULT '[]'",
            [],
        )?;
    }
    Ok(())
}

fn ensure_log_metadata_columns(conn: &Connection) -> rusqlite::Result<()> {
    let mut existing = HashSet::new();
    {
        let mut stmt = conn.prepare("PRAGMA table_info(habit_logs)")?;
        let rows = stmt.query_map([], |row| row.get::<_, String>(1))?;
        for name in rows {
            existing.insert(name?);
        }
    }
    if !existing.contains("time_minutes") {
        conn.execute("ALTER TABLE habit_logs ADD COLUMN time_minutes INTEGER", [])?;
    }
    if !existing.contains("tags") {
        conn.execute(
            "ALTER TABLE habit_logs ADD COLUMN tags TEXT NOT NULL DEFAULT ''",
            [],
        )?;
    }
    Ok(())
}

fn normalize_habit_history(mut history: Vec<HabitChange>) -> Vec<HabitChange> {
    history.sort_by_key(|entry| entry.changed_on);
    let mut clean: Vec<HabitChange> = Vec::new();
    for mut entry in history {
        entry.weekly_target = entry.weekly_target.min(7);
        entry.schedule_mask &= 0x7f;
        if entry.schedule_mask == 0x7f {
            entry.schedule_mask = 0;
        }
        if entry.target.is_some_and(|value| !value.is_finite() || value <= 0.0) {
            entry.target = None;
        }
        if let Some(last) = clean.last_mut() {
            if last.changed_on == entry.changed_on {
                *last = entry;
                continue;
            }
        }
        clean.push(entry);
    }
    if clean.len() > 30 {
        clean.drain(0..clean.len() - 30);
    }
    clean
}

fn parse_habit_history(text: &str) -> Vec<HabitChange> {
    let history: Vec<HabitChange> = serde_json::from_str(text).unwrap_or_default();
    normalize_habit_history(history)
}

fn invalid_sync(message: impl Into<String>) -> rusqlite::Error {
    rusqlite::Error::InvalidParameterName(message.into())
}

fn json_error(error: serde_json::Error) -> rusqlite::Error {
    rusqlite::Error::InvalidParameterName(format!("json de sincronización inválido: {error}"))
}

fn payload_str(payload: &Value, key: &str) -> rusqlite::Result<String> {
    payload
        .get(key)
        .and_then(Value::as_str)
        .map(str::to_string)
        .ok_or_else(|| invalid_sync(format!("falta el campo de texto {key}")))
}

fn operation_from_row(row: &rusqlite::Row<'_>) -> rusqlite::Result<Operation> {
    let payload_text: String = row.get(5)?;
    let payload: Value = serde_json::from_str(&payload_text).map_err(json_error)?;
    Ok(Operation {
        v: 1,
        op_id: row.get(0)?,
        device_id: row.get(1)?,
        stamp: Stamp {
            wall_ms: row.get(2)?,
            counter: row.get(3)?,
        },
        kind: row.get(4)?,
        payload,
    })
}

fn habit_payload(habit: &Habit) -> Value {
    json!({
        "id": habit.uuid,
        "name": habit.name,
        "entry_mode": habit.entry_mode.db_name(),
        "unit": habit.unit,
        "target": habit.target,
        "step": habit.step,
        "icon_key": habit.icon_key,
        "color_key": habit.color_key,
        "position": habit.position,
        "archived": habit.archived,
        "paused": habit.paused,
        "schedule_mask": habit.schedule_mask,
        "weekly_target": habit.weekly_target,
        "goal_direction": habit.goal_direction.as_db(),
        "history": habit.history
    })
}

fn new_pair_code() -> String {
    let bytes = Uuid::new_v4().into_bytes();
    let value = u32::from_be_bytes([bytes[0], bytes[1], bytes[2], bytes[3]]);
    format!("{:06}", value % 1_000_000)
}

#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct ImportSummary {
    pub habits: usize,
    pub logs: usize,
    pub diary: usize,
    pub photos: usize,
}

fn validate_backup(bundle: &BackupBundle) -> Result<(), String> {
    if bundle.format != BACKUP_FORMAT {
        return Err(format!(
            "El archivo no es una copia de Astronium (formato «{}»).",
            bundle.format
        ));
    }
    if bundle.version != BACKUP_VERSION {
        return Err(format!(
            "La copia usa la versión {} y esta app sólo entiende la {}.",
            bundle.version, BACKUP_VERSION
        ));
    }
    let mut ids = HashSet::new();
    for habit in &bundle.habits {
        if habit.id.trim().is_empty() || !ids.insert(habit.id.clone()) {
            return Err("La copia tiene hábitos sin id o con un id repetido.".into());
        }
        if habit.name.trim().is_empty() {
            return Err("Hay un hábito sin nombre en la copia.".into());
        }
        if !matches!(habit.entry_mode.as_str(), "CHECK" | "QUANTITY" | "DURATION" | "SCALE") {
            return Err(format!("Tipo de hábito desconocido: {}", habit.entry_mode));
        }
        if !habit.step.is_finite() || habit.step <= 0.0 {
            return Err(format!("El paso de «{}» no es válido.", habit.name));
        }
        if let Some(target) = habit.target {
            if !target.is_finite() || target <= 0.0 {
                return Err(format!("La meta de «{}» no es válida.", habit.name));
            }
        }
        if habit.position < 0 {
            return Err(format!("La posición de «{}» no es válida.", habit.name));
        }
        if habit.schedule_mask > 0x7f
            || habit.weekly_target > 7
            || !matches!(habit.goal_direction.as_str(), "at_least" | "at_most")
        {
            return Err(format!("La frecuencia de «{}» no es válida.", habit.name));
        }
        for change in &habit.history {
            if NaiveDate::parse_from_str(&change.changed_on, "%Y-%m-%d").is_err()
                || change.schedule_mask > 0x7f
                || change.weekly_target > 7
                || change.target.is_some_and(|target| !target.is_finite() || target <= 0.0)
                || !matches!(change.goal_direction.as_str(), "at_least" | "at_most")
            {
                return Err(format!("El historial de «{}» no es válido.", habit.name));
            }
        }
    }
    for log in &bundle.logs {
        if !ids.contains(&log.habit_id) {
            return Err(format!("Un registro apunta a un hábito ausente: {}", log.habit_id));
        }
        if NaiveDate::parse_from_str(&log.date, "%Y-%m-%d").is_err() {
            return Err(format!("Fecha de registro inválida: {}", log.date));
        }
        if !log.value.is_finite() {
            return Err(format!("Valor de registro inválido en {}", log.date));
        }
        if log.time_minutes.is_some_and(|minutes| minutes >= 24 * 60) {
            return Err(format!("Hora de registro inválida en {}", log.date));
        }
    }
    for entry in &bundle.diary {
        if NaiveDate::parse_from_str(&entry.date, "%Y-%m-%d").is_err() {
            return Err(format!("Fecha de diario inválida: {}", entry.date));
        }
        for hash in &entry.photo_ids {
            if !valid_photo_hash(hash) {
                return Err(format!("La página {} tiene una foto con hash inválido.", entry.date));
            }
        }
    }
    let mut photo_hashes = HashSet::new();
    for photo in &bundle.photos {
        if !valid_photo_hash(&photo.hash) || !photo_hashes.insert(photo.hash.clone()) {
            return Err("La copia tiene fotos con hash inválido o repetido.".into());
        }
        if photo.mime != "image/jpeg" {
            return Err(format!("Tipo de foto no admitido en la copia: {}", photo.mime));
        }
        let bytes = base64::engine::general_purpose::STANDARD
            .decode(photo.data.as_bytes())
            .map_err(|_| format!("Los datos de la foto {} no son base64 válido.", photo.hash))?;
        let actual: String = Sha256::digest(&bytes)
            .iter()
            .map(|byte| format!("{byte:02x}"))
            .collect();
        if actual != photo.hash {
            return Err("El contenido de una foto no coincide con su hash.".into());
        }
    }
    Ok(())
}

fn valid_photo_hash(hash: &str) -> bool {
    hash.len() == 64 && hash.chars().all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase())
}

struct Lcg(u32);

impl Lcg {
    fn new(seed: u32) -> Self {
        Self(seed.wrapping_mul(747796405).wrapping_add(2891336453))
    }

    fn next_u32(&mut self) -> u32 {
        self.0 = self.0.wrapping_mul(1664525).wrapping_add(1013904223);
        self.0
    }

    fn next_f64(&mut self) -> f64 {
        ((self.next_u32() >> 8) as f64) / (1u32 << 24) as f64
    }

    fn range_i32(&mut self, low: i32, high: i32) -> i32 {
        low + (self.next_u32() % (high - low) as u32) as i32
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::NaiveDate;

    fn today() -> NaiveDate {
        NaiveDate::from_ymd_opt(2026, 12, 30).unwrap()
    }

    #[test]
    fn seed_load_and_mutations_round_trip() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.ensure_demo_data(today()).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.habits.len(), 6);
        assert_eq!(state.completed_on(today()), 4);
        assert_eq!(state.diary.len(), 4);

        let water = state.habits.iter().find(|h| h.name == "Beber agua").unwrap().clone();
        repo.add_step(&water, today()).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.value_on(water.id, today()), Some(7.0));

        let walk = state.habits.iter().find(|h| h.name == "Caminar al aire libre").unwrap().clone();
        repo.set_check(walk.id, today(), true).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.completed_on(today()), 5);

        let id = repo
            .add_habit("Tomar sol", EntryMode::Check, "", None, 1.0, "leaf", "gold")
            .unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.habits.iter().filter(|h| h.id == id).count(), 1);

        repo.save_diary(today(), "Una página nueva.", &["#Calma".into(), "sol".into(), "sol".into()])
            .unwrap();
        let state = repo.load_state(today()).unwrap();
        let entry = state.diary.get(&today()).unwrap();
        assert_eq!(entry.body, "Una página nueva.");
        assert_eq!(entry.tags, vec!["calma".to_string(), "sol".to_string()]);
    }

    #[test]
    fn set_log_value_can_restore_a_previous_value_or_clear_it() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.ensure_demo_data(today()).unwrap();
        let state = repo.load_state(today()).unwrap();
        let water = state.habits.iter().find(|h| h.name == "Beber agua").unwrap().clone();
        assert_eq!(state.value_on(water.id, today()), Some(6.0));

        repo.set_check(water.id, today(), false).unwrap();
        assert_eq!(repo.load_state(today()).unwrap().value_on(water.id, today()), None);
        let cleared = repo.outbox_operations().unwrap().pop().unwrap();
        assert_eq!(cleared.kind, "log.set");
        assert!(cleared.payload.get("value").is_some_and(Value::is_null));

        repo.set_log_value(water.id, today(), Some(7.0)).unwrap();
        repo.add_step(&water, today()).unwrap();
        assert_eq!(repo.load_state(today()).unwrap().value_on(water.id, today()), Some(8.0));
        repo.set_log_value(water.id, today(), Some(7.0)).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.value_on(water.id, today()), Some(7.0));
        let restored = repo.outbox_operations().unwrap().pop().unwrap();
        assert_eq!(restored.kind, "log.set");
        assert_eq!(restored.payload["value"], 7.0);
    }

    #[test]
    fn log_notes_travel_with_values_and_backups() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.ensure_demo_data(today()).unwrap();
        let state = repo.load_state(today()).unwrap();
        let water = state.habits.iter().find(|h| h.name == "Beber agua").unwrap().clone();
        repo.set_log_details(
            water.id,
            today(),
            Some("  con calma  "),
            Some(1290),
            &["noche".to_string(), "Calma".to_string()],
        )
        .unwrap();
        repo.set_log_note(water.id, today(), Some("  con calma  ")).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.note_on(water.id, today()), Some("con calma"));
        assert_eq!(state.time_on(water.id, today()), Some(1290));
        assert_eq!(state.tags_on(water.id, today()), Some(&["calma".to_string(), "noche".to_string()][..]));
        repo.add_step(&water, today()).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.value_on(water.id, today()), Some(7.0));
        assert_eq!(state.note_on(water.id, today()), Some("con calma"));
        assert_eq!(state.time_on(water.id, today()), Some(1290));
        assert_eq!(state.tags_on(water.id, today()), Some(&["calma".to_string(), "noche".to_string()][..]));
        let operations = repo.outbox_operations().unwrap();
        assert!(operations.iter().any(|op| {
            op.kind == "log.set"
                && op.payload["note"] == "con calma"
                && op.payload["time_minutes"] == 1290
                && op.payload["tags"] == json!(["calma", "noche"])
        }));

        let backup = repo.backup_bundle().unwrap();
        assert!(backup.logs.iter().any(|log| {
            log.note.as_deref() == Some("con calma")
                && log.time_minutes == Some(1290)
                && log.tags == vec!["calma".to_string(), "noche".to_string()]
        }));
        let mut restored = Repository::open_in_memory().unwrap();
        restored.import_backup_replace(&backup).unwrap();
        let state = restored.load_state(today()).unwrap();
        let restored_water = state.habits.iter().find(|h| h.name == "Beber agua").unwrap();
        assert_eq!(state.note_on(restored_water.id, today()), Some("con calma"));
        assert_eq!(state.time_on(restored_water.id, today()), Some(1290));
        assert_eq!(state.tags_on(restored_water.id, today()), Some(&["calma".to_string(), "noche".to_string()][..]));

        repo.set_log_value(water.id, today(), None).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.value_on(water.id, today()), None);
        assert_eq!(state.note_on(water.id, today()), None);
        assert_eq!(state.time_on(water.id, today()), None);
        assert_eq!(state.tags_on(water.id, today()), None);
    }

    #[test]
    fn reset_demo_returns_to_the_seeded_state() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.ensure_demo_data(today()).unwrap();
        let water = repo
            .load_state(today())
            .unwrap()
            .habits
            .into_iter()
            .find(|h| h.name == "Beber agua")
            .unwrap();
        repo.add_step(&water, today()).unwrap();
        repo.reset_demo(today()).unwrap();
        let state = repo.load_state(today()).unwrap();
        let water_after = state.habits.iter().find(|h| h.name == "Beber agua").unwrap();
        assert_eq!(state.value_on(water_after.id, today()), Some(6.0));
        assert_eq!(state.habits.len(), 6);
    }

    #[test]
    fn local_edits_are_journaled_and_remote_apply_is_idempotent() {
        let mut client = Repository::open_in_memory().unwrap();
        let habit_id = client
            .add_habit("Nuevo hábito", EntryMode::Check, "", None, 1.0, "leaf", "gold")
            .unwrap();
        client.set_check(habit_id, today(), true).unwrap();
        let ops = client.outbox_operations().unwrap();
        assert_eq!(ops.iter().map(|o| o.kind.as_str()).collect::<Vec<_>>(), vec!["habit.upsert", "log.set"]);
        assert_eq!(client.outbox_count().unwrap(), 2);

        let mut host = Repository::open_in_memory().unwrap();
        assert!(host.record_incoming_as_host(&ops[0]).unwrap());
        assert!(host.record_incoming_as_host(&ops[1]).unwrap());
        assert!(!host.record_incoming_as_host(&ops[0]).unwrap());
        let host_state = host.load_state(today()).unwrap();
        assert_eq!(host_state.habits.len(), 1);
        assert_eq!(host_state.value_on(host_state.habits[0].id, today()), Some(1.0));

        let seq = host.max_server_seq().unwrap();
        let returned = host.server_operations_since(0).unwrap();
        assert_eq!(returned.len(), 2);
        assert_eq!(seq, 2);

        let mut other = Repository::open_in_memory().unwrap();
        for op in &returned {
            assert!(other.apply_remote_operation(op).unwrap());
        }
        for op in &returned {
            assert!(!other.apply_remote_operation(op).unwrap());
        }
        let other_state = other.load_state(today()).unwrap();
        assert_eq!(other_state.habits.len(), 1);
        assert_eq!(other_state.value_on(other_state.habits[0].id, today()), Some(1.0));
    }

    #[test]
    fn lww_rejects_stale_remote_and_delete_leaves_tombstone() {
        let mut repo = Repository::open_in_memory().unwrap();
        let id = repo
            .add_habit("Reciente", EntryMode::Check, "", None, 1.0, "leaf", "gold")
            .unwrap();
        let created = repo.outbox_operations().unwrap().last().unwrap().clone();
        repo.ack_outbox(&[created.op_id.clone()]).unwrap();

        let mut older = created.clone();
        older.op_id = "remote-old".to_string();
        older.device_id = "otro".to_string();
        older.stamp.wall_ms -= 50;
        older.payload["name"] = json!("Antiguo");
        assert!(repo.apply_remote_operation(&older).unwrap());
        assert_eq!(repo.load_state(today()).unwrap().habits[0].name, "Reciente");

        let mut newer = created.clone();
        newer.op_id = "remote-new".to_string();
        newer.device_id = "otro".to_string();
        newer.stamp.wall_ms += 100;
        newer.payload["name"] = json!("Remoto");
        assert!(repo.apply_remote_operation(&newer).unwrap());
        assert_eq!(repo.load_state(today()).unwrap().habits[0].name, "Remoto");

        repo.delete_habit(id).unwrap();
        assert_eq!(repo.outbox_operations().unwrap().last().unwrap().kind, "habit.delete");

        let mut resurrect = created.clone();
        resurrect.op_id = "remote-resurrect".to_string();
        resurrect.device_id = "otro".to_string();
        resurrect.stamp.wall_ms -= 10;
        resurrect.payload["name"] = json!("Resucitado");
        repo.apply_remote_operation(&resurrect).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert!(state.habits.iter().all(|habit| habit.name != "Resucitado"));
    }

    #[test]
    fn numeric_add_operations_accumulate_once_each() {
        let mut repo = Repository::open_in_memory().unwrap();
        let id = repo
            .add_habit("Agua", EntryMode::Quantity, "vasos", Some(8.0), 1.0, "drop", "sky")
            .unwrap();
        let habit = repo
            .load_state(today())
            .unwrap()
            .habits
            .into_iter()
            .find(|h| h.id == id)
            .unwrap();
        repo.add_step(&habit, today()).unwrap();
        repo.add_step(&habit, today()).unwrap();
        assert_eq!(repo.load_state(today()).unwrap().value_on(id, today()), Some(2.0));
        let ops = repo.outbox_operations().unwrap();
        assert_eq!(ops.len(), 3);
        let adds: Vec<_> = ops.iter().filter(|o| o.kind == "log.add").collect();
        assert_eq!(adds.len(), 2);

        let mut client = Repository::open_in_memory().unwrap();
        for op in &ops {
            client.apply_remote_operation(op).unwrap();
        }
        let state = client.load_state(today()).unwrap();
        assert_eq!(state.value_on(state.habits[0].id, today()), Some(2.0));
    }

    #[test]
    fn backup_round_trip_restores_data_and_rebuilds_journal() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.ensure_demo_data(today()).unwrap();
        let before = repo.backup_bundle().unwrap();
        let json = repo.export_backup_json().unwrap();
        let parsed = Repository::parse_backup_json(&json).unwrap();
        assert_eq!(parsed.habits, before.habits);
        assert_eq!(parsed.logs, before.logs);
        assert_eq!(parsed.diary, before.diary);
        assert_eq!(parsed.habits.len(), 6);

        repo.save_diary(today(), "", &[]).unwrap();
        let summary = repo.import_backup_replace(&parsed).unwrap();
        assert_eq!(summary.habits, before.habits.len());
        assert_eq!(summary.logs, before.logs.len());
        assert_eq!(summary.diary, before.diary.len());
        let after = repo.backup_bundle().unwrap();
        assert_eq!(after.habits, before.habits);
        assert_eq!(after.logs, before.logs);
        assert_eq!(after.diary, before.diary);
        assert!(repo.outbox_count().unwrap() > 0);
        assert_eq!(repo.max_server_seq().unwrap(), 0);
        assert!(repo.load_state(today()).unwrap().diary.contains_key(&today()));

        let mut invalid = parsed.clone();
        invalid.habits[0].name.clear();
        assert!(repo.import_backup_replace(&invalid).is_err());
        assert_eq!(repo.backup_bundle().unwrap().habits.len(), before.habits.len());
    }

    #[test]
    fn habit_update_archive_restore_and_delete_are_synced() {
        let mut repo = Repository::open_in_memory().unwrap();
        let id = repo
            .add_habit("Caminar", EntryMode::Check, "", None, 1.0, "walk", "sage")
            .unwrap();
        repo.set_check(id, today(), true).unwrap();
        let uuid = repo.load_state(today()).unwrap().habits[0].uuid.clone();
        repo.update_habit(
            id,
            "Caminar más",
            EntryMode::Duration,
            "min",
            Some(30.0),
            5.0,
            "walk",
            "sage",
        )
        .unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.habits[0].name, "Caminar más");
        assert_eq!(state.habits[0].entry_mode, EntryMode::Duration);
        assert_eq!(state.habits[0].target, Some(30.0));
        assert_eq!(state.habits[0].step, 5.0);
        assert_eq!(state.habits[0].history.len(), 1);
        // update_habit registra el cambio con la fecha real (Utc::now), no la fecha fija del fixture.
        assert_eq!(state.habits[0].history[0].changed_on, Utc::now().date_naive());
        assert_eq!(state.habits[0].history[0].target, Some(30.0));
        assert_eq!(state.habits[0].history[0].goal_direction, GoalDirection::AtLeast);

        repo.set_habit_paused(id, true).unwrap();
        assert_eq!(repo.load_state(today()).unwrap().active_habits().count(), 0);
        assert!(repo.load_state(today()).unwrap().habits[0].paused);
        let paused_op = repo.outbox_operations().unwrap().pop().unwrap();
        assert_eq!(paused_op.payload["paused"], true);
        repo.set_habit_paused(id, false).unwrap();
        assert_eq!(repo.load_state(today()).unwrap().active_habits().count(), 1);
        repo.set_habit_schedule_mask(id, 1).unwrap();
        let scheduled_state = repo.load_state(today()).unwrap();
        assert_eq!(scheduled_state.habits[0].schedule_mask, 1);
        assert_eq!(scheduled_state.habits[0].history.len(), 1);
        assert_eq!(scheduled_state.habits[0].history[0].schedule_mask, 1);
        let schedule_op = repo.outbox_operations().unwrap().pop().unwrap();
        assert_eq!(schedule_op.payload["schedule_mask"], 1);
        assert_eq!(schedule_op.payload["history"][0]["schedule_mask"], 1);
        let mut scheduled_replay = Repository::open_in_memory().unwrap();
        for op in repo.outbox_operations().unwrap() {
            scheduled_replay.apply_remote_operation(&op).unwrap();
        }
        assert_eq!(scheduled_replay.load_state(today()).unwrap().habits[0].schedule_mask, 1);
        repo.set_habit_weekly_target(id, 3).unwrap();
        let weekly_state = repo.load_state(today()).unwrap();
        assert_eq!(weekly_state.habits[0].weekly_target, 3);
        assert_eq!(weekly_state.habits[0].history[0].weekly_target, 3);
        let weekly_op = repo.outbox_operations().unwrap().pop().unwrap();
        assert_eq!(weekly_op.payload["weekly_target"], 3);
        assert_eq!(weekly_op.payload["history"][0]["weekly_target"], 3);
        repo.set_habit_weekly_target(id, 0).unwrap();
        repo.set_habit_goal_direction(id, GoalDirection::AtMost).unwrap();
        assert_eq!(
            repo.load_state(today()).unwrap().habits[0].goal_direction,
            GoalDirection::AtMost
        );
        let direction_op = repo.outbox_operations().unwrap().pop().unwrap();
        assert_eq!(direction_op.payload["goal_direction"], "at_most");
        assert_eq!(direction_op.payload["history"].as_array().unwrap().len(), 1);
        assert_eq!(direction_op.payload["history"][0]["goal_direction"], "at_most");
        let bundle = repo.backup_bundle().unwrap();
        assert_eq!(bundle.habits[0].goal_direction, "at_most");
        assert_eq!(bundle.habits[0].history.len(), 1);
        assert_eq!(bundle.habits[0].history[0].goal_direction, "at_most");
        let mut imported = Repository::open_in_memory().unwrap();
        imported.import_backup_replace(&bundle).unwrap();
        assert_eq!(
            imported.load_state(today()).unwrap().habits[0].goal_direction,
            GoalDirection::AtMost
        );
        assert_eq!(
            imported.load_state(today()).unwrap().habits[0].history[0].goal_direction,
            GoalDirection::AtMost
        );

        repo.set_habit_archived(id, true).unwrap();
        assert_eq!(repo.load_state(today()).unwrap().active_habits().count(), 0);
        assert_eq!(repo.load_state(today()).unwrap().habits.len(), 1);
        repo.set_habit_archived(id, false).unwrap();
        assert_eq!(repo.load_state(today()).unwrap().active_habits().count(), 1);
        repo.delete_habit(id).unwrap();
        assert!(repo.load_state(today()).unwrap().habits.is_empty());
        assert!(repo.load_state(today()).unwrap().logs.is_empty());
        let ops = repo.outbox_operations().unwrap();
        assert_eq!(ops.last().unwrap().kind, "habit.delete");
        assert_eq!(ops.last().unwrap().payload["id"], uuid);

        let mut host = Repository::open_in_memory().unwrap();
        for op in &ops {
            host.record_incoming_as_host(op).unwrap();
        }
        let host_state = host.load_state(today()).unwrap();
        assert!(host_state.habits.is_empty());
        assert!(host_state.logs.is_empty());
    }

    #[test]
    fn habit_order_moves_up_down_and_replays_in_another_client() {
        let mut repo = Repository::open_in_memory().unwrap();
        let first = repo
            .add_habit("Uno", EntryMode::Check, "", None, 1.0, "walk", "sage")
            .unwrap();
        let second = repo
            .add_habit("Dos", EntryMode::Check, "", None, 1.0, "walk", "sage")
            .unwrap();
        let third = repo
            .add_habit("Tres", EntryMode::Check, "", None, 1.0, "walk", "sage")
            .unwrap();
        let order = |repo: &Repository| -> Vec<String> {
            repo.load_state(today())
                .unwrap()
                .active_habits()
                .map(|habit| habit.name.clone())
                .collect()
        };
        assert_eq!(order(&repo), vec!["Uno", "Dos", "Tres"]);
        assert!(!repo.move_habit(first, -1).unwrap());
        assert!(!repo.move_habit(third, 1).unwrap());
        let before = repo.outbox_operations().unwrap().len();
        assert!(repo.move_habit(second, -1).unwrap());
        assert_eq!(order(&repo), vec!["Dos", "Uno", "Tres"]);
        let operations = repo.outbox_operations().unwrap();
        assert_eq!(operations.len(), before + 2);
        assert!(operations
            .iter()
            .rev()
            .take(2)
            .all(|operation| operation.kind == "habit.upsert"));

        let mut other = Repository::open_in_memory().unwrap();
        for operation in &operations {
            other.record_incoming_as_host(operation).unwrap();
        }
        assert_eq!(order(&other), vec!["Dos", "Uno", "Tres"]);

        assert!(repo.move_habit(first, 1).unwrap());
        assert_eq!(order(&repo), vec!["Dos", "Tres", "Uno"]);
    }

    #[test]
    fn diary_photo_ids_are_journaled_and_replayed() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.save_diary(today(), "Un día con foto.", &["calma".into()])
            .unwrap();
        let hash = "a".repeat(64);
        repo.add_diary_photo(today(), &hash).unwrap();
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.diary.get(&today()).unwrap().photos, vec![hash.clone()]);
        let ops = repo.outbox_operations().unwrap();
        let last = ops.last().unwrap();
        assert_eq!(last.kind, "diary.set");
        assert_eq!(last.payload["photo_ids"][0], hash);

        let mut host = Repository::open_in_memory().unwrap();
        for op in &ops {
            host.record_incoming_as_host(op).unwrap();
        }
        assert_eq!(
            host.load_state(today()).unwrap().diary.get(&today()).unwrap().photos,
            vec![hash.clone()]
        );
        repo.remove_diary_photo(today(), &hash).unwrap();
        assert!(repo.load_state(today()).unwrap().diary.get(&today()).unwrap().photos.is_empty());
        assert!(repo.backup_bundle().unwrap().diary.iter().all(|entry| entry.photo_ids.is_empty()));
    }

    #[test]
    fn diary_photos_are_limited_to_three() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.save_diary(today(), "Una página con fotos.", &["calma".into()])
            .unwrap();
        for hash in ["a".repeat(64), "b".repeat(64), "c".repeat(64)] {
            repo.add_diary_photo(today(), &hash).unwrap();
        }
        let error = repo.add_diary_photo(today(), &"d".repeat(64)).unwrap_err();
        assert!(error.to_string().contains("tres fotos"));
        let state = repo.load_state(today()).unwrap();
        assert_eq!(state.diary.get(&today()).unwrap().photos.len(), 3);
        let last = repo.outbox_operations().unwrap().last().unwrap().clone();
        assert_eq!(last.kind, "diary.set");
        assert_eq!(last.payload["photo_ids"].as_array().unwrap().len(), 3);
    }
}
