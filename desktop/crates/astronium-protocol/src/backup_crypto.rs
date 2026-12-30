//! Optional password encryption for portable Astronium JSON backups.
//!
//! The format is deliberately small and identical on Android (JCA):
//! PBKDF2-HMAC-SHA256 with 210,000 iterations derives a 256-bit key from the
//! password and a random 16-byte salt. AES-256-GCM then protects the UTF-8
//! backup JSON with a random 12-byte nonce and an authenticated format label
//! as additional data. The envelope itself is still ordinary JSON, so a file
//! chooser can recognise it; its `format` field is distinct from a plain
//! backup and a plaintext backup must not include any account or token data.

use aes_gcm::aead::{Aead, KeyInit, Payload};
use aes_gcm::{Aes256Gcm, Nonce};
use base64::Engine as _;
use serde::{Deserialize, Serialize};
use sha2::Sha256;

pub const ENCRYPTED_BACKUP_FORMAT: &str = "astronium-encrypted-backup";
pub const ENCRYPTED_BACKUP_VERSION: i32 = 1;
pub const ENCRYPTED_BACKUP_KDF: &str = "PBKDF2-HMAC-SHA256";
pub const ENCRYPTED_BACKUP_ITERATIONS: u32 = 210_000;
pub const ENCRYPTED_BACKUP_CIPHER: &str = "AES-256-GCM";
pub const ENCRYPTED_BACKUP_AAD: &[u8] = b"astronium-encrypted-backup:v1";

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq, Eq)]
pub struct EncryptedBackup {
    pub format: String,
    pub version: i32,
    pub kdf: String,
    pub iterations: u32,
    pub salt: String,
    pub cipher: String,
    pub nonce: String,
    pub ciphertext: String,
}

pub fn is_encrypted_backup(text: &str) -> bool {
    serde_json::from_str::<serde_json::Value>(text)
        .ok()
        .and_then(|value| value.get("format").and_then(|f| f.as_str()).map(str::to_owned))
        .as_deref()
        == Some(ENCRYPTED_BACKUP_FORMAT)
}

fn derive_key(password: &str, salt: &[u8], iterations: u32) -> Result<[u8; 32], String> {
    let mut key = [0u8; 32];
    pbkdf2::pbkdf2_hmac::<Sha256>(
        password.as_bytes(),
        salt,
        iterations,
        &mut key,
    );
    Ok(key)
}

fn random_bytes(length: usize) -> Result<Vec<u8>, String> {
    let mut bytes = vec![0u8; length];
    getrandom::getrandom(&mut bytes)
        .map_err(|_| "El sistema no pudo generar números aleatorios seguros.".to_string())?;
    Ok(bytes)
}

pub fn encrypt_backup(json: &str, password: &str) -> Result<String, String> {
    if password.chars().count() < 8 {
        return Err("Usa una contraseña de al menos 8 caracteres.".into());
    }
    let salt = random_bytes(16)?;
    let nonce = random_bytes(12)?;
    let key = derive_key(password, &salt, ENCRYPTED_BACKUP_ITERATIONS)?;
    let cipher = Aes256Gcm::new_from_slice(&key)
        .map_err(|_| "No se pudo preparar el cifrado de la copia.".to_string())?;
    let ciphertext = cipher
        .encrypt(
            Nonce::from_slice(&nonce),
            Payload {
                msg: json.as_bytes(),
                aad: ENCRYPTED_BACKUP_AAD,
            },
        )
        .map_err(|_| "No se pudo cifrar la copia de seguridad.".to_string())?;
    let envelope = EncryptedBackup {
        format: ENCRYPTED_BACKUP_FORMAT.into(),
        version: ENCRYPTED_BACKUP_VERSION,
        kdf: ENCRYPTED_BACKUP_KDF.into(),
        iterations: ENCRYPTED_BACKUP_ITERATIONS,
        salt: base64::engine::general_purpose::STANDARD.encode(salt),
        cipher: ENCRYPTED_BACKUP_CIPHER.into(),
        nonce: base64::engine::general_purpose::STANDARD.encode(nonce),
        ciphertext: base64::engine::general_purpose::STANDARD.encode(ciphertext),
    };
    serde_json::to_string_pretty(&envelope)
        .map_err(|e| format!("No se pudo preparar la copia cifrada: {e}"))
}

pub fn decrypt_backup(text: &str, password: &str) -> Result<String, String> {
    let envelope: EncryptedBackup = serde_json::from_str(text)
        .map_err(|_| "El archivo no tiene el formato de una copia cifrada de Astronium.".to_string())?;
    if envelope.format != ENCRYPTED_BACKUP_FORMAT || envelope.version != ENCRYPTED_BACKUP_VERSION {
        return Err("La copia usa un formato de cifrado que esta versión todavía no entiende.".into());
    }
    if envelope.kdf != ENCRYPTED_BACKUP_KDF || envelope.cipher != ENCRYPTED_BACKUP_CIPHER {
        return Err("La copia usa un cifrado que esta versión no puede abrir.".into());
    }
    if envelope.iterations == 0 || envelope.iterations > 2_000_000 {
        return Err("La copia cifrada tiene un número de iteraciones no admitido.".into());
    }
    let salt = base64::engine::general_purpose::STANDARD
        .decode(envelope.salt.as_bytes())
        .map_err(|_| "La sal de la copia cifrada no es válida.".to_string())?;
    let nonce = base64::engine::general_purpose::STANDARD
        .decode(envelope.nonce.as_bytes())
        .map_err(|_| "El nonce de la copia cifrada no es válido.".to_string())?;
    let ciphertext = base64::engine::general_purpose::STANDARD
        .decode(envelope.ciphertext.as_bytes())
        .map_err(|_| "El contenido cifrado no es base64 válido.".to_string())?;
    if salt.is_empty() || nonce.len() != 12 {
        return Err("La copia cifrada tiene parámetros con un tamaño no admitido.".into());
    }
    let key = derive_key(password, &salt, envelope.iterations)?;
    let cipher = Aes256Gcm::new_from_slice(&key)
        .map_err(|_| "No se pudo preparar el descifrado de la copia.".to_string())?;
    let plaintext = cipher
        .decrypt(
            Nonce::from_slice(&nonce),
            Payload {
                msg: &ciphertext,
                aad: ENCRYPTED_BACKUP_AAD,
            },
        )
        .map_err(|_| "La contraseña no es correcta o la copia está dañada.".to_string())?;
    String::from_utf8(plaintext)
        .map_err(|_| "La copia descifrada no contiene texto UTF-8 válido.".to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encrypted_backup_round_trips_and_hides_the_plaintext() {
        let json = r#"{"format":"astronium-backup","version":1,"nota":"diario privado"}"#;
        let encrypted = encrypt_backup(json, "una contraseña larga").unwrap();
        assert!(is_encrypted_backup(&encrypted));
        assert!(!encrypted.contains("diario privado"));
        assert_eq!(
            decrypt_backup(&encrypted, "una contraseña larga").unwrap(),
            json
        );
    }

    #[test]
    fn encrypted_backup_rejects_wrong_password_and_tampering() {
        let encrypted = encrypt_backup("hola privado", "contraseña correcta").unwrap();
        assert!(decrypt_backup(&encrypted, "contraseña incorrecta").is_err());
        let mut envelope: EncryptedBackup = serde_json::from_str(&encrypted).unwrap();
        let mut bytes = base64::engine::general_purpose::STANDARD
            .decode(envelope.ciphertext.as_bytes())
            .unwrap();
        bytes[0] ^= 0x01;
        envelope.ciphertext = base64::engine::general_purpose::STANDARD.encode(bytes);
        assert!(decrypt_backup(&serde_json::to_string(&envelope).unwrap(), "contraseña correcta").is_err());
    }

    #[test]
    fn encrypted_backup_requires_a_non_short_password() {
        assert!(encrypt_backup("{}", "corta").is_err());
    }

}
