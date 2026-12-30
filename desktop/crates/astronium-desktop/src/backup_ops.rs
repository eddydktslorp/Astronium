use crate::photo_ops;
use astronium_protocol::{BackupBundle, BackupPhoto};
use astronium_store::Repository;
use base64::Engine as _;
use chrono::Local;
use std::collections::HashSet;
use std::fs;
use std::path::{Path, PathBuf};

pub fn default_backup_folder() -> PathBuf {
    let base = std::env::var_os("USERPROFILE")
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from("."));
    base.join("Documents").join("Copias de Astronium")
}

fn timestamp() -> String {
    Local::now().format("%Y%m%d-%H%M%S-%3f").to_string()
}

pub fn read_backup(path: &Path) -> Result<BackupBundle, String> {
    let text = fs::read_to_string(path)
        .map_err(|e| format!("No se pudo leer «{}»: {e}", path.display()))?;
    Repository::parse_backup_json(&text)
}

pub fn read_backup_text_with_password(
    text: &str,
    password: Option<&str>,
) -> Result<BackupBundle, String> {
    if astronium_protocol::is_encrypted_backup(text) {
        let password = password.filter(|value| !value.is_empty()).ok_or_else(|| {
            "Esta copia está cifrada. Escribe su contraseña para abrirla.".to_string()
        })?;
        let plain = astronium_protocol::decrypt_backup(text, password)?;
        Repository::parse_backup_json(&plain)
            .map_err(|e| format!("La copia descifrada no es válida: {e}"))
    } else {
        Repository::parse_backup_json(text)
    }
}

pub fn read_backup_with_password(
    path: &Path,
    password: Option<&str>,
) -> Result<BackupBundle, String> {
    let text = fs::read_to_string(path)
        .map_err(|e| format!("No se pudo leer «{}»: {e}", path.display()))?;
    read_backup_text_with_password(&text, password)
}

/// Builds a portable backup, adding the JPEG bytes for every locally available
/// photo referenced by a diary page. Missing files are left as photo_ids so a
/// sync can still provide them later.
pub fn bundle_with_photos(
    repo: &Repository,
    photos_dir: &Path,
) -> Result<BackupBundle, String> {
    let mut bundle = repo.backup_bundle().map_err(|e| e.to_string())?;
    let mut hashes: Vec<String> = bundle
        .diary
        .iter()
        .flat_map(|entry| entry.photo_ids.iter().cloned())
        .filter(|hash| photo_ops::valid_hash(hash))
        .collect();
    hashes.sort();
    hashes.dedup();
    for hash in hashes {
        if let Ok(bytes) = fs::read(photo_ops::photo_path(photos_dir, &hash)) {
            bundle.photos.push(BackupPhoto {
                hash,
                mime: "image/jpeg".into(),
                data: base64::engine::general_purpose::STANDARD.encode(bytes),
            });
        }
    }
    Ok(bundle)
}

pub fn write_snapshot(
    repo: &Repository,
    photos_dir: &Path,
    folder: &Path,
    retention: usize,
) -> Result<PathBuf, String> {
    let bundle = bundle_with_photos(repo, photos_dir)?;
    let json = serde_json::to_string_pretty(&bundle)
        .map_err(|e| format!("No se pudo serializar la copia: {e}"))?;
    fs::create_dir_all(folder)
        .map_err(|e| format!("No se pudo crear la carpeta de copias: {e}"))?;
    let path = folder.join(format!("astronium-backup-{}.json", timestamp()));
    let temp = path.with_extension("json.tmp");
    fs::write(&temp, json).map_err(|e| format!("No se pudo escribir la copia: {e}"))?;
    fs::rename(&temp, &path).map_err(|e| format!("No se pudo cerrar la copia: {e}"))?;
    prune_snapshots(folder, retention)?;
    Ok(path)
}

/// Writes a password-protected copy. Automatic snapshots remain readable JSON;
/// this manual export is the opt-in encrypted variant.
pub fn write_encrypted_snapshot(
    repo: &Repository,
    photos_dir: &Path,
    folder: &Path,
    retention: usize,
    password: &str,
) -> Result<PathBuf, String> {
    let bundle = bundle_with_photos(repo, photos_dir)?;
    let json = serde_json::to_string_pretty(&bundle)
        .map_err(|e| format!("No se pudo serializar la copia: {e}"))?;
    let encrypted = astronium_protocol::encrypt_backup(&json, password)?;
    fs::create_dir_all(folder)
        .map_err(|e| format!("No se pudo crear la carpeta de copias: {e}"))?;
    let path = folder.join(format!(
        "astronium-backup-{}-cifrada.json",
        timestamp()
    ));
    let temp = path.with_extension("json.tmp");
    fs::write(&temp, encrypted)
        .map_err(|e| format!("No se pudo escribir la copia cifrada: {e}"))?;
    fs::rename(&temp, &path)
        .map_err(|e| format!("No se pudo cerrar la copia cifrada: {e}"))?;
    prune_snapshots(folder, retention)?;
    Ok(path)
}

/// Validates and restores embedded JPEG bytes before replacing the database.
pub fn restore_photos(bundle: &BackupBundle, photos_dir: &Path) -> Result<(), String> {
    for photo in &bundle.photos {
        let bytes = base64::engine::general_purpose::STANDARD
            .decode(photo.data.as_bytes())
            .map_err(|_| format!("Los datos de la foto {} no son base64 válido.", photo.hash))?;
        photo_ops::save_photo_bytes(photos_dir, &photo.hash, &bytes)?;
    }
    Ok(())
}

/// After a successful replace, removes photo files that no imported diary page
/// references anymore. Files referenced by photo_ids without embedded bytes are
/// kept, so a following sync can still resolve them.
pub fn prune_unreferenced_photos(bundle: &BackupBundle, photos_dir: &Path) {
    let referenced: HashSet<&str> = bundle
        .diary
        .iter()
        .flat_map(|entry| entry.photo_ids.iter().map(String::as_str))
        .collect();
    let Ok(entries) = fs::read_dir(photos_dir) else {
        return;
    };
    for entry in entries.flatten() {
        let path = entry.path();
        if path.extension().and_then(|e| e.to_str()) != Some("jpg") {
            continue;
        }
        let Some(stem) = path.file_stem().and_then(|s| s.to_str()) else {
            continue;
        };
        if photo_ops::valid_hash(stem) && !referenced.contains(stem) {
            let _ = fs::remove_file(path);
        }
    }
}

pub fn prune_snapshots(folder: &Path, retention: usize) -> Result<(), String> {
    if retention == 0 {
        return Ok(());
    }
    let mut snapshots: Vec<PathBuf> = fs::read_dir(folder)
        .map_err(|e| format!("No se pudo revisar la carpeta de copias: {e}"))?
        .filter_map(|entry| entry.ok().map(|e| e.path()))
        .filter(|path| {
            path.extension().and_then(|e| e.to_str()) == Some("json")
                && path
                    .file_name()
                    .and_then(|n| n.to_str())
                    .is_some_and(|name| name.starts_with("astronium-backup-"))
        })
        .collect();
    snapshots.sort();
    if snapshots.len() > retention {
        for old in &snapshots[..snapshots.len() - retention] {
            fs::remove_file(old)
                .map_err(|e| format!("No se pudo retirar una copia antigua: {e}"))?;
        }
    }
    Ok(())
}

pub fn latest_snapshot(folder: &Path) -> Option<PathBuf> {
    fs::read_dir(folder)
        .ok()?
        .filter_map(|entry| entry.ok().map(|e| e.path()))
        .filter(|path| {
            path.extension().and_then(|e| e.to_str()) == Some("json")
                && path
                    .file_name()
                    .and_then(|n| n.to_str())
                    .is_some_and(|name| name.starts_with("astronium-backup-"))
        })
        .max_by(|a, b| a.file_name().cmp(&b.file_name()))
}

fn csv_escape(value: &str) -> String {
    if value.contains([',', '"', '\n', '\r']) {
        format!("\"{}\"", value.replace('"', "\"\""))
    } else {
        value.to_string()
    }
}

pub fn csv_tables(bundle: &BackupBundle) -> Vec<(&'static str, String)> {
    let mut habits = String::from(
        "uuid,name,entry_mode,unit,target,step,icon_key,color_key,position,archived,paused,schedule_mask,weekly_target,goal_direction\n",
    );
    for habit in &bundle.habits {
        habits.push_str(&format!(
            "{},{},{},{},{},{},{},{},{},{},{},{},{},{}\n",
            csv_escape(&habit.id),
            csv_escape(&habit.name),
            csv_escape(&habit.entry_mode),
            csv_escape(&habit.unit),
            habit.target.map(|v| v.to_string()).unwrap_or_default(),
            habit.step,
            csv_escape(&habit.icon_key),
            csv_escape(&habit.color_key),
            habit.position,
            habit.archived,
            habit.paused,
            habit.schedule_mask,
            habit.weekly_target,
            csv_escape(&habit.goal_direction)
        ));
    }
    let mut logs = String::from("habit_id,date,value,note,time_minutes,tags\n");
    for log in &bundle.logs {
        logs.push_str(&format!(
            "{},{},{},{},{},{}\n",
            csv_escape(&log.habit_id),
            csv_escape(&log.date),
            log.value,
            csv_escape(log.note.as_deref().unwrap_or("")),
            log.time_minutes.map(|v| v.to_string()).unwrap_or_default(),
            csv_escape(&log.tags.join("|"))
        ));
    }
    let mut diary = String::from("date,body,tags,photo_ids\n");
    for entry in &bundle.diary {
        diary.push_str(&format!(
            "{},{},{},{}\n",
            csv_escape(&entry.date),
            csv_escape(&entry.body),
            csv_escape(&entry.tags.join("|")),
            csv_escape(&entry.photo_ids.join("|"))
        ));
    }
    vec![("habitos", habits), ("registros", logs), ("diario", diary)]
}

pub fn write_csv_export(repo: &Repository, folder: &Path) -> Result<Vec<PathBuf>, String> {
    let bundle = repo.backup_bundle().map_err(|e| e.to_string())?;
    fs::create_dir_all(folder)
        .map_err(|e| format!("No se pudo crear la carpeta de exportación: {e}"))?;
    let stamp = timestamp();
    let mut written = Vec::new();
    for (name, content) in csv_tables(&bundle) {
        let path = folder.join(format!("astronium-{name}-{stamp}.csv"));
        fs::write(&path, content).map_err(|e| format!("No se pudo escribir {name}: {e}"))?;
        written.push(path);
    }
    Ok(written)
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::NaiveDate;

    #[test]
    fn csv_exports_escape_and_snapshot_round_trips() {
        let mut repo = Repository::open_in_memory().unwrap();
        repo.ensure_demo_data(NaiveDate::from_ymd_opt(2026, 12, 30).unwrap())
            .unwrap();
        repo.save_diary(
            NaiveDate::from_ymd_opt(2026, 12, 30).unwrap(),
            "Una frase, con coma y \"comillas\".",
            &["calma".into()],
        )
        .unwrap();
        let dir = std::env::current_dir()
            .unwrap()
            .join("target")
            .join(format!("backup-test-{}-{}", std::process::id(), Local::now().timestamp_micros()));
        let photos_dir = dir.join("photos");
        fs::create_dir_all(&photos_dir).unwrap();
        let photo_bytes = b"bytes que representan un jpeg valido";
        let photo_hash = photo_ops::sha256_hex(photo_bytes);
        photo_ops::save_photo_bytes(&photos_dir, &photo_hash, photo_bytes).unwrap();
        repo.add_diary_photo(NaiveDate::from_ymd_opt(2026, 12, 30).unwrap(), &photo_hash)
            .unwrap();
        let bundle = bundle_with_photos(&repo, &photos_dir).unwrap();
        assert_eq!(bundle.photos.len(), 1);
        assert_eq!(bundle.photos[0].hash, photo_hash);
        assert_eq!(bundle.photos[0].mime, "image/jpeg");
        let tables = csv_tables(&bundle);
        assert_eq!(tables.len(), 3);
        assert!(tables[0].1.starts_with("uuid,name,entry_mode"));
        assert!(tables[0].1.lines().next().unwrap().ends_with(",archived,paused,schedule_mask,weekly_target,goal_direction"));
        assert!(tables[2].1.contains("\"Una frase, con coma y \"\"comillas\"\".\""));

        let path = write_snapshot(&repo, &photos_dir, &dir, 5).unwrap();
        let restored = read_backup(&path).unwrap();
        assert_eq!(restored.habits, bundle.habits);
        assert_eq!(restored.logs, bundle.logs);
        assert_eq!(restored.diary, bundle.diary);
        assert_eq!(restored.photos, bundle.photos);
        let restored_photos = dir.join("restored-photos");
        restore_photos(&restored, &restored_photos).unwrap();
        assert_eq!(
            fs::read(photo_ops::photo_path(&restored_photos, &photo_hash)).unwrap(),
            photo_bytes
        );
        let mut corrupted = restored.clone();
        corrupted.photos[0].data = "AAAA".into();
        let bad_json = serde_json::to_string(&corrupted).unwrap();
        assert!(Repository::parse_backup_json(&bad_json).is_err());
        let csvs = write_csv_export(&repo, &dir).unwrap();
        assert_eq!(csvs.len(), 3);
        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn encrypted_snapshot_needs_the_password_and_keeps_photos() {
        let mut repo = Repository::open_in_memory().unwrap();
        let day = NaiveDate::from_ymd_opt(2026, 12, 30).unwrap();
        repo.ensure_demo_data(day).unwrap();
        let dir = std::env::current_dir()
            .unwrap()
            .join("target")
            .join(format!(
                "encrypted-backup-test-{}-{}",
                std::process::id(),
                Local::now().timestamp_micros()
            ));
        let photos_dir = dir.join("photos");
        fs::create_dir_all(&photos_dir).unwrap();
        let photo_bytes = b"jpeg secreto para la copia cifrada";
        let hash = photo_ops::sha256_hex(photo_bytes);
        photo_ops::save_photo_bytes(&photos_dir, &hash, photo_bytes).unwrap();
        repo.add_diary_photo(day, &hash).unwrap();

        let path = write_encrypted_snapshot(&repo, &photos_dir, &dir, 5, "clave de prueba").unwrap();
        let raw = fs::read_to_string(&path).unwrap();
        assert!(raw.contains("astronium-encrypted-backup"));
        assert!(!raw.contains("astronium-backup"));
        assert!(read_backup(&path).is_err());
        assert!(read_backup_with_password(&path, None).is_err());
        assert!(read_backup_with_password(&path, Some("clave equivocada")).is_err());

        let restored = read_backup_with_password(&path, Some("clave de prueba")).unwrap();
        assert!(restored
            .diary
            .iter()
            .find(|entry| entry.date == "2026-12-30")
            .unwrap()
            .photo_ids
            .contains(&hash));
        assert_eq!(restored.photos.len(), 1);
        assert_eq!(restored.photos[0].hash, hash);
        let _ = fs::remove_dir_all(dir);
    }
}
