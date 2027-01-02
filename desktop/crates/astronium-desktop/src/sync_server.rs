use astronium_protocol::{PairRequest, PairResponse, SyncRequest, SyncResponse};
use astronium_store::Repository;
use base64::Engine as _;
use crate::photo_ops::{photo_path, photos_dir_for_db, save_photo_bytes, valid_hash};
use rcgen::CertifiedKey;
use sha2::{Digest, Sha256};
use serde_json::{json, Value};
use std::fs;
use std::net::{IpAddr, UdpSocket};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::thread;
use std::time::Duration;
use tiny_http::{Header, Method, Request, Response, Server, SslConfig};

// Resolución de conflictos entre clientes: last-write-wins (LWW) por
// (wall_ms, counter, device_id, op_id). Los borrados dejan una tombstone en
// `entity_versions`; no se elimina la versión, así una copia antigua no puede
// revivir una entidad borrada. El GET admite ETag / If-None-Match para no
// reenviar el historial cuando el cursor no cambió.

pub const HOST_PORT: u16 = 39731;

pub struct HostServer {
    pub port: u16,
    pub address: String,
    pub local_addresses: Vec<String>,
    pub token: String,
    pub pair_code: String,
    pub server_id: String,
    /// SHA-256 of the self-signed certificate, lowercase hex.
    pub fingerprint: String,
    /// Short human-comparable code derived from the certificate fingerprint.
    pub security_code: String,
    pub error: Option<String>,
    generation: Arc<AtomicU64>,
    stop: Arc<AtomicBool>,
}

impl HostServer {
    pub fn start_with_wakeup(
        db_path: PathBuf,
        wake_ui: Option<Arc<dyn Fn() + Send + Sync>>,
    ) -> Self {
        let mut repo = match Repository::open(&db_path) {
            Ok(repo) => repo,
            Err(error) => return Self::failed(format!("No se pudo abrir la base de datos: {error}")),
        };
        let server_id = match repo.get_or_create_device_id() {
            Ok(id) => id,
            Err(error) => return Self::failed(format!("No se pudo leer el id del anfitrión: {error}")),
        };
        let token = match repo.get_or_create_host_token() {
            Ok(token) => token,
            Err(error) => return Self::failed(format!("No se pudo preparar el token: {error}")),
        };
        let pair_code = match repo.get_or_create_pair_code() {
            Ok(code) => code,
            Err(error) => return Self::failed(format!("No se pudo preparar el código: {error}")),
        };
        let local_addresses = local_ipv4s();
        let (certificate, private_key, fingerprint) =
            match load_or_create_tls_identity(&db_path, &local_addresses) {
                Ok(identity) => identity,
                Err(error) => return Self::failed(error),
            };
        let server = match Server::https(
            ("0.0.0.0", HOST_PORT),
            SslConfig {
                certificate: certificate.into_bytes(),
                private_key: private_key.into_bytes(),
            },
        ) {
            Ok(server) => server,
            Err(error) => {
                return Self::failed(format!(
                    "El puerto {HOST_PORT} no está disponible ({error}). Cierra la otra instancia o el programa que lo use."
                ))
            }
        };
        let primary = local_addresses
            .first()
            .cloned()
            .unwrap_or_else(|| "127.0.0.1".into());
        let generation = Arc::new(AtomicU64::new(0));
        let stop = Arc::new(AtomicBool::new(false));
        let thread_generation = Arc::clone(&generation);
        let thread_stop = Arc::clone(&stop);
        let thread_db = db_path.clone();
        let _ = thread::Builder::new()
            .name("astronium-lan-host".into())
            .spawn(move || {
                while !thread_stop.load(Ordering::Relaxed) {
                    match server.recv_timeout(Duration::from_millis(500)) {
                        Ok(Some(request)) => {
                            if let Err(error) = handle_request(
                                request,
                                &thread_db,
                                &thread_generation,
                                wake_ui.as_deref(),
                            ) {
                                eprintln!("Astronium sync host: {error}");
                            }
                        }
                        Ok(None) => {}
                        Err(_) => break,
                    }
                }
            });
        Self {
            port: HOST_PORT,
            address: format!("https://{primary}:{HOST_PORT}"),
            local_addresses,
            token,
            pair_code,
            server_id,
            security_code: security_code_from_fingerprint(&fingerprint),
            fingerprint,
            error: None,
            generation,
            stop,
        }
    }

    fn failed(error: String) -> Self {
        Self {
            port: HOST_PORT,
            address: String::new(),
            local_addresses: Vec::new(),
            token: String::new(),
            pair_code: String::new(),
            server_id: String::new(),
            fingerprint: String::new(),
            security_code: String::new(),
            error: Some(error),
            generation: Arc::new(AtomicU64::new(0)),
            stop: Arc::new(AtomicBool::new(false)),
        }
    }

    pub fn generation(&self) -> u64 {
        self.generation.load(Ordering::Relaxed)
    }

}

fn decode_certificate_pem(pem: &str) -> Result<Vec<u8>, String> {
    let body: String = pem
        .lines()
        .filter(|line| !line.starts_with("-----"))
        .collect::<Vec<_>>()
        .join("");
    base64::engine::general_purpose::STANDARD
        .decode(body.trim())
        .map_err(|error| format!("El certificado TLS guardado no es válido: {error}"))
}

pub fn certificate_fingerprint(pem: &str) -> Result<String, String> {
    let der = decode_certificate_pem(pem)?;
    Ok(Sha256::digest(&der).iter().map(|b| format!("{b:02x}")).collect())
}

/// Four groups of four hex characters (64 bits) that the user compares between the
/// desktop window and the Android pairing dialog. The complete pin is kept locally.
pub fn security_code_from_fingerprint(fingerprint: &str) -> String {
    let clean: String = fingerprint
        .chars()
        .filter(|c| c.is_ascii_hexdigit())
        .take(16)
        .collect::<String>()
        .to_ascii_uppercase();
    clean
        .as_bytes()
        .chunks(4)
        .map(|chunk| String::from_utf8_lossy(chunk).into_owned())
        .collect::<Vec<_>>()
        .join(" ")
}

/// Compact JSON carried by the pairing QR. It only contains connection data that
/// the host shows on screen anyway; the pair code can be rotated at any time.
pub fn pairing_payload_for(url: &str, pair_code: &str, security_code: &str) -> String {
    json!({
        "type": "astronium-pair",
        "version": 1,
        "url": url,
        "code": pair_code,
        "security": security_code,
    })
    .to_string()
}

pub fn pairing_payload(host: &HostServer) -> String {
    pairing_payload_for(&host.address, &host.pair_code, &host.security_code)
}

/// The LAN certificate is created once per data directory. It is self-signed, so the
/// Android client authenticates it by comparing the SHA-256 pin entered by the user.
fn load_or_create_tls_identity(
    db_path: &Path,
    addresses: &[String],
) -> Result<(String, String, String), String> {
    let directory = db_path.parent().unwrap_or_else(|| Path::new("."));
    let certificate_path = directory.join("lan-cert.pem");
    let private_key_path = directory.join("lan-key.pem");
    if certificate_path.is_file() && private_key_path.is_file() {
        let certificate = fs::read_to_string(&certificate_path)
            .map_err(|error| format!("No se pudo leer el certificado TLS: {error}"))?;
        let private_key = fs::read_to_string(&private_key_path)
            .map_err(|error| format!("No se pudo leer la clave TLS: {error}"))?;
        let fingerprint = certificate_fingerprint(&certificate)?;
        return Ok((certificate, private_key, fingerprint));
    }

    let mut names = vec![
        "localhost".to_string(),
        "127.0.0.1".to_string(),
        "10.0.2.2".to_string(),
    ];
    for address in addresses {
        if !names.contains(address) {
            names.push(address.clone());
        }
    }
    let CertifiedKey { cert, signing_key } =
        rcgen::generate_simple_self_signed(names).map_err(|error| {
            format!("No se pudo generar el certificado TLS para la red local: {error}")
        })?;
    let certificate = cert.pem();
    let private_key = signing_key.serialize_pem();
    fs::write(&certificate_path, &certificate)
        .map_err(|error| format!("No se pudo guardar el certificado TLS: {error}"))?;
    fs::write(&private_key_path, &private_key)
        .map_err(|error| format!("No se pudo guardar la clave TLS: {error}"))?;
    let der = cert.der().as_ref().to_vec();
    let fingerprint = Sha256::digest(&der).iter().map(|b| format!("{b:02x}")).collect();
    Ok((certificate, private_key, fingerprint))
}

impl Drop for HostServer {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::Relaxed);
    }
}

fn local_ipv4s() -> Vec<String> {
    let mut result = Vec::new();
    if let Ok(socket) = UdpSocket::bind("0.0.0.0:0") {
        if socket.connect("8.8.8.8:80").is_ok() {
            if let Ok(address) = socket.local_addr() {
                if let IpAddr::V4(ip) = address.ip() {
                    result.push(ip.to_string());
                }
            }
        }
    }
    result
}

fn respond_json(request: Request, status: u16, value: &Value) {
    let header = Header::from_bytes(
        &b"Content-Type"[..],
        &b"application/json; charset=utf-8"[..],
    )
    .expect("cabecera ASCII válida");
    let response = Response::from_string(value.to_string())
        .with_status_code(status)
        .with_header(header);
    let _ = request.respond(response);
}

fn respond_json_with_etag(request: Request, status: u16, value: &Value, etag: &str) {
    let content = Header::from_bytes(
        &b"Content-Type"[..],
        &b"application/json; charset=utf-8"[..],
    )
    .expect("cabecera ASCII válida");
    let tag = Header::from_bytes(&b"ETag"[..], etag.as_bytes()).expect("ETag ASCII válido");
    let response = Response::from_string(value.to_string())
        .with_status_code(status)
        .with_header(content)
        .with_header(tag);
    let _ = request.respond(response);
}

fn respond_not_modified(request: Request, etag: &str) {
    let tag = Header::from_bytes(&b"ETag"[..], etag.as_bytes()).expect("ETag ASCII válido");
    let _ = request.respond(Response::from_string(String::new()).with_status_code(304).with_header(tag));
}

fn sync_etag(server_id: &str, cursor: &str) -> String {
    format!("\"astronium-{server_id}-{cursor}\"")
}

fn header_token(request: &Request) -> Option<String> {
    request
        .headers()
        .iter()
        .find(|h| h.field.equiv("X-Astronium-Token"))
        .map(|h| h.value.as_str().to_string())
}

fn header_value(request: &Request, name: &'static str) -> Option<String> {
    request
        .headers()
        .iter()
        .find(|h| h.field.equiv(name))
        .map(|h| h.value.as_str().to_string())
}

fn handle_request(
    mut request: Request,
    db_path: &PathBuf,
    generation: &Arc<AtomicU64>,
    wake_ui: Option<&(dyn Fn() + Send + Sync)>,
) -> Result<(), String> {
    let path = request.url().split('?').next().unwrap_or("").to_string();
    let method = request.method().clone();
    if let Some(hash) = path.strip_prefix("/api/photo/") {
        let mut repo = Repository::open(db_path).map_err(|e| e.to_string())?;
        let expected = repo.get_or_create_host_token().map_err(|e| e.to_string())?;
        if header_token(&request).as_deref() != Some(expected.as_str()) {
            respond_json(request, 401, &json!({"error": "Token de sincronización inválido"}));
            return Ok(());
        }
        if !valid_hash(hash) {
            respond_json(request, 400, &json!({"error": "Hash de foto inválido"}));
            return Ok(());
        }
        let photos_dir = photos_dir_for_db(db_path);
        if method == Method::Get {
            match std::fs::read(photo_path(&photos_dir, hash)) {
                Ok(bytes) => {
                    if let Ok(header) = Header::from_bytes(&b"Content-Type"[..], &b"image/jpeg"[..]) {
                        let _ = request.respond(Response::from_data(bytes).with_header(header));
                    } else {
                        respond_json(request, 500, &json!({"error": "No se pudo construir la respuesta"}));
                    }
                }
                Err(_) => respond_json(request, 404, &json!({"error": "Foto no encontrada"})),
            }
        } else if method == Method::Post {
            let mut bytes = Vec::new();
            request
                .as_reader()
                .read_to_end(&mut bytes)
                .map_err(|e| format!("No se pudo leer la foto: {e}"))?;
            let digest = Sha256::digest(&bytes);
            let actual: String = digest.iter().map(|b| format!("{b:02x}")).collect();
            if actual != hash {
                respond_json(request, 400, &json!({"error": "El contenido de la foto no coincide con su hash"}));
                return Ok(());
            }
            match save_photo_bytes(&photos_dir, hash, &bytes) {
                Ok(_) => respond_json(
                    request,
                    200,
                    &json!({"hash": hash, "bytes": bytes.len()}),
                ),
                Err(error) => respond_json(request, 400, &json!({"error": error})),
            }
        } else {
            respond_json(request, 405, &json!({"error": "Método no permitido"}));
        }
        return Ok(());
    }
    let mut body = String::new();
    if method == Method::Post {
        request
            .as_reader()
            .read_to_string(&mut body)
            .map_err(|e| format!("No se pudo leer el cuerpo: {e}"))?;
    }
    match (method, path.as_str()) {
        (Method::Get, "/api/ping") => {
            let mut repo = Repository::open(db_path).map_err(|e| e.to_string())?;
            let server_id = repo.get_or_create_device_id().map_err(|e| e.to_string())?;
            respond_json(
                request,
                200,
                &json!({
                    "protocol": 1,
                    "server_id": server_id,
                    "name": "Astronium",
                    "requires_pairing": true
                }),
            );
        }
        (Method::Post, "/api/pair") => {
            let pair: PairRequest = match serde_json::from_str(&body) {
                Ok(pair) => pair,
                Err(_) => {
                    respond_json(request, 400, &json!({"error": "Solicitud de emparejamiento inválida"}));
                    return Ok(());
                }
            };
            let mut repo = Repository::open(db_path).map_err(|e| e.to_string())?;
            let expected = repo.get_or_create_pair_code().map_err(|e| e.to_string())?;
            if pair.code != expected {
                respond_json(request, 403, &json!({"error": "Código de emparejamiento incorrecto"}));
                return Ok(());
            }
            let token = repo.get_or_create_host_token().map_err(|e| e.to_string())?;
            let server_id = repo.get_or_create_device_id().map_err(|e| e.to_string())?;
            respond_json(
                request,
                200,
                &json!(PairResponse { token, server_id }),
            );
        }
        (Method::Get, "/api/sync") => {
            let mut repo = Repository::open(db_path).map_err(|e| e.to_string())?;
            let expected = repo.get_or_create_host_token().map_err(|e| e.to_string())?;
            if header_token(&request).as_deref() != Some(expected.as_str()) {
                respond_json(request, 401, &json!({"error": "Token de sincronización inválido"}));
                return Ok(());
            }
            let cursor = request
                .url()
                .split_once('?')
                .and_then(|(_, query)| query.split('&').find_map(|part| part.strip_prefix("cursor=")))
                .map(str::to_string);
            let poll = SyncRequest::new("android", cursor, Vec::new());
            match process_sync(&mut repo, &poll) {
                Ok(response) => {
                    let etag = sync_etag(&response.device_id, &response.cursor);
                    if header_value(&request, "If-None-Match").as_deref() == Some(etag.as_str()) {
                        respond_not_modified(request, &etag);
                    } else {
                        let value = serde_json::to_value(response).map_err(|e| e.to_string())?;
                        respond_json_with_etag(request, 200, &value, &etag);
                    }
                }
                Err(error) => respond_json(request, 400, &json!({"error": error})),
            }
        }
        (Method::Post, "/api/sync") => {
            let mut repo = Repository::open(db_path).map_err(|e| e.to_string())?;
            let expected = repo.get_or_create_host_token().map_err(|e| e.to_string())?;
            if header_token(&request).as_deref() != Some(expected.as_str()) {
                respond_json(request, 401, &json!({"error": "Token de sincronización inválido"}));
                return Ok(());
            }
            let sync: SyncRequest = match serde_json::from_str(&body) {
                Ok(sync) => sync,
                Err(error) => {
                    respond_json(
                        request,
                        400,
                        &json!({"error": format!("Petición de sincronización inválida: {error}")}),
                    );
                    return Ok(());
                }
            };
            if sync.v != 1 || sync.message_type != "request" {
                respond_json(request, 400, &json!({"error": "Versión o tipo de sincronización no soportado"}));
                return Ok(());
            }
            let before = repo.max_server_seq().map_err(|e| e.to_string())?;
            match process_sync(&mut repo, &sync) {
                Ok(response) => {
                    let after = repo.max_server_seq().map_err(|e| e.to_string())?;
                    if after != before {
                        generation.fetch_add(1, Ordering::Relaxed);
                        if let Some(wake) = wake_ui {
                            wake();
                        }
                    }
                    let etag = sync_etag(&response.device_id, &response.cursor);
                    let value = serde_json::to_value(response).map_err(|e| e.to_string())?;
                    respond_json_with_etag(request, 200, &value, &etag);
                }
                Err(error) => {
                    respond_json(request, 400, &json!({"error": error}));
                }
            }
        }
        _ => respond_json(request, 404, &json!({"error": "Ruta no encontrada"})),
    }
    Ok(())
}

/// Apply a client's queued operations and return the ordered changes since its cursor.
pub fn process_sync(
    repo: &mut Repository,
    request: &SyncRequest,
) -> Result<SyncResponse, String> {
    repo.flush_outbox_to_server_log()
        .map_err(|e| format!("No se pudo publicar la cola del anfitrión: {e}"))?;

    let mut incoming = request.operations.clone();
    incoming.sort_by(|a, b| {
        (a.stamp.wall_ms, a.stamp.counter, &a.device_id, &a.op_id).cmp(&(
            b.stamp.wall_ms,
            b.stamp.counter,
            &b.device_id,
            &b.op_id,
        ))
    });
    for op in &incoming {
        repo.record_incoming_as_host(op)
            .map_err(|e| format!("No se pudo aplicar {} ({}): {e}", op.kind, op.op_id))?;
    }
    let max_seq = repo.max_server_seq().map_err(|e| e.to_string())?;
    let mut full_snapshot_required = false;
    let since = match &request.cursor {
        None => 0,
        Some(cursor) => match cursor.parse::<i64>() {
            Ok(seq) if seq >= 0 && seq <= max_seq => seq,
            _ => {
                full_snapshot_required = true;
                0
            }
        },
    };
    let operations = repo
        .server_operations_since(since)
        .map_err(|e| e.to_string())?;
    let ack = request
        .operations
        .iter()
        .map(|op| op.op_id.clone())
        .collect();
    let device_id = repo.get_or_create_device_id().map_err(|e| e.to_string())?;
    Ok(SyncResponse {
        v: 1,
        message_type: "response".into(),
        device_id,
        cursor: max_seq.to_string(),
        ack,
        operations,
        full_snapshot_required,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use astronium_core::EntryMode;
    use chrono::NaiveDate;

    #[test]
    fn host_applies_client_ops_and_returns_changes_since_cursor() {
        let day = NaiveDate::from_ymd_opt(2026, 12, 30).unwrap();
        let mut client = Repository::open_in_memory().unwrap();
        let habit_id = client
            .add_habit("Caminar", EntryMode::Check, "", None, 1.0, "walk", "sage")
            .unwrap();
        client.set_check(habit_id, day, true).unwrap();
        let ops = client.outbox_operations().unwrap();
        assert_eq!(ops.len(), 2);

        let mut host = Repository::open_in_memory().unwrap();
        let request = SyncRequest::new("android-test", None, ops.clone());
        let response = process_sync(&mut host, &request).unwrap();
        assert_eq!(response.ack.len(), 2);
        assert_eq!(response.operations.len(), 2);
        assert!(!response.full_snapshot_required);
        assert_eq!(response.cursor, "2");
        assert_eq!(host.load_state(day).unwrap().habits.len(), 1);

        let again = process_sync(&mut host, &request).unwrap();
        assert_eq!(again.operations.len(), 2);
        assert_eq!(host.load_state(day).unwrap().habits.len(), 1);

        let poll = SyncRequest::new("android-test", Some(response.cursor.clone()), vec![]);
        let quiet = process_sync(&mut host, &poll).unwrap();
        assert!(quiet.operations.is_empty());
        assert_eq!(quiet.cursor, "2");

        host.add_habit("Leer", EntryMode::Duration, "min", Some(10.0), 5.0, "book", "peach")
            .unwrap();
        let more = process_sync(&mut host, &poll).unwrap();
        assert_eq!(more.operations.last().unwrap().kind, "habit.upsert");
        assert!(more.operations.iter().any(|op| op.kind == "habit.upsert"));
        assert_eq!(more.cursor, "3");
    }

    #[test]
    fn tls_identity_is_reused_and_its_security_code_is_stable() {
        let test_root = PathBuf::from(env!("CARGO_MANIFEST_DIR"))
            .join("target")
            .join("test-tmp");
        let _ = std::fs::create_dir_all(&test_root);
        let dir = test_root.join(format!(
            "astronium-tls-identity-test-{}",
            std::process::id()
        ));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let db_path = dir.join("astronium.db");
        let addresses = vec!["192.168.1.50".to_string()];

        let (certificate, key, fingerprint) =
            load_or_create_tls_identity(&db_path, &addresses).unwrap();
        assert_eq!(fingerprint.len(), 64);
        assert!(fingerprint.chars().all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase()));
        assert_eq!(certificate_fingerprint(&certificate).unwrap(), fingerprint);
        let security_code = security_code_from_fingerprint(&fingerprint);
        assert_eq!(
            security_code,
            fingerprint[..16]
                .to_ascii_uppercase()
                .as_bytes()
                .chunks(4)
                .map(|chunk| String::from_utf8_lossy(chunk))
                .collect::<Vec<_>>()
                .join(" ")
        );
        let payload = pairing_payload_for("https://192.168.1.50:39731", "976329", &security_code);
        let parsed: Value = serde_json::from_str(&payload).unwrap();
        assert_eq!(parsed["type"], "astronium-pair");
        assert_eq!(parsed["version"], 1);
        assert_eq!(parsed["url"], "https://192.168.1.50:39731");
        assert_eq!(parsed["code"], "976329");
        assert_eq!(parsed["security"], security_code);
        assert!(dir.join("lan-cert.pem").is_file());
        assert!(dir.join("lan-key.pem").is_file());

        let (again_certificate, again_key, again_fingerprint) =
            load_or_create_tls_identity(&db_path, &addresses).unwrap();
        assert_eq!(again_certificate, certificate);
        assert_eq!(again_key, key);
        assert_eq!(again_fingerprint, fingerprint);
        let _ = std::fs::remove_dir_all(&dir);
    }
}
