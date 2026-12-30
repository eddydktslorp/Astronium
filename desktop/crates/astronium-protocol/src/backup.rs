//! Portable JSON backup used for manual exports, automatic snapshots and restores.

use serde::{Deserialize, Serialize};

pub const BACKUP_FORMAT: &str = "astronium-backup";
pub const BACKUP_VERSION: u32 = 1;

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct BackupHabitChange {
    pub changed_on: String,
    #[serde(default)]
    pub schedule_mask: u32,
    #[serde(default)]
    pub weekly_target: u32,
    #[serde(default)]
    pub target: Option<f64>,
    #[serde(default = "default_goal_direction")]
    pub goal_direction: String,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct BackupHabit {
    pub id: String,
    pub name: String,
    pub entry_mode: String,
    pub unit: String,
    pub target: Option<f64>,
    pub step: f64,
    pub icon_key: String,
    pub color_key: String,
    pub position: i32,
    pub archived: bool,
    #[serde(default)]
    pub paused: bool,
    #[serde(default)]
    pub schedule_mask: u32,
    #[serde(default)]
    pub weekly_target: u32,
    #[serde(default = "default_goal_direction")]
    pub goal_direction: String,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub history: Vec<BackupHabitChange>,
}

fn default_goal_direction() -> String {
    "at_least".to_string()
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct BackupLog {
    pub habit_id: String,
    pub date: String,
    pub value: f64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub note: Option<String>,
    /// Minutos desde medianoche; ausente en copias anteriores.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub time_minutes: Option<u32>,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub tags: Vec<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct BackupDiary {
    pub date: String,
    pub body: String,
    pub tags: Vec<String>,
    #[serde(default)]
    pub photo_ids: Vec<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct BackupPhoto {
    pub hash: String,
    pub mime: String,
    /// Standard base64 of the normalized JPEG named by `hash`.
    pub data: String,
}

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct BackupBundle {
    pub format: String,
    pub version: u32,
    pub exported_at: String,
    pub habits: Vec<BackupHabit>,
    pub logs: Vec<BackupLog>,
    pub diary: Vec<BackupDiary>,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub photos: Vec<BackupPhoto>,
}

impl BackupBundle {
    pub fn new(
        exported_at: impl Into<String>,
        habits: Vec<BackupHabit>,
        logs: Vec<BackupLog>,
        diary: Vec<BackupDiary>,
    ) -> Self {
        Self {
            format: BACKUP_FORMAT.into(),
            version: BACKUP_VERSION,
            exported_at: exported_at.into(),
            habits,
            logs,
            diary,
            photos: Vec::new(),
        }
    }

    pub fn with_photos(mut self, photos: Vec<BackupPhoto>) -> Self {
        self.photos = photos;
        self
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn backup_round_trips_through_json() {
        let bundle = BackupBundle::new(
            "2026-12-30T12:00:00Z",
            vec![BackupHabit {
                id: "00000000-0000-4000-8000-000000000001".into(),
                name: "Leer".into(),
                entry_mode: "DURATION".into(),
                unit: "min".into(),
                target: Some(20.0),
                step: 5.0,
                icon_key: "book".into(),
                color_key: "peach".into(),
                position: 0,
                archived: false,
                paused: false,
                schedule_mask: 0,
                weekly_target: 0,
                goal_direction: "at_least".into(),
                history: Vec::new(),
            }],
            vec![BackupLog {
                habit_id: "00000000-0000-4000-8000-000000000001".into(),
                date: "2026-12-30".into(),
                value: 20.0,
                note: Some("Lectura tranquila".into()),
                time_minutes: Some(1290),
                tags: vec!["noche".into()],
            }],
            vec![BackupDiary {
                date: "2026-12-30".into(),
                body: "Una página.".into(),
                tags: vec!["calma".into()],
                photo_ids: Vec::new(),
            }],
        );
        let text = serde_json::to_string(&bundle).unwrap();
        let decoded: BackupBundle = serde_json::from_str(&text).unwrap();
        assert_eq!(decoded, bundle);
        assert_eq!(decoded.format, BACKUP_FORMAT);
        assert_eq!(decoded.version, BACKUP_VERSION);
    }
}
