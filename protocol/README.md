# Protocolo de Astronium

**Versión 1 · contrato e implementación inicial de sincronización LAN**

El escritorio Rust es el anfitrión y Android el cliente. Ambos guardan un registro de operaciones, se emparejan con un código de seis dígitos y sincronizan por la red local mediante **HTTPS** con certificado propio y código de seguridad TLS.

## Archivos

- [`v1/operation.schema.json`](v1/operation.schema.json): una operación idempotente de hábitos, registros o diario.
- [`v1/sync.schema.json`](v1/sync.schema.json): sobre de petición y respuesta de una ronda de sincronización.
- [`v1/examples.json`](v1/examples.json): ejemplos válidos de operaciones y de una ronda.
- [`v1/backup.schema.json`](v1/backup.schema.json): copia portable JSON de hábitos, registros y diario; `photos` opcional incrusta las imágenes locales en base64 con su hash.
- [`v1/encrypted-backup.schema.json`](v1/encrypted-backup.schema.json) y [`v1/encrypted-backup.example.json`](v1/encrypted-backup.example.json): sobre `astronium-encrypted-backup` que envuelve una copia UTF-8 con PBKDF2-HMAC-SHA256 y AES-256-GCM.

Los esquemas usan JSON Schema 2020-12.

## Modelo de operaciones

- `habit.upsert` (crear, editar, archivar o restaurar) y `habit.delete` (borrado definitivo).
- `log.set` (fija o limpia el valor diario y, opcionalmente, una nota de hasta 280 caracteres) y `log.add` (incrementa una cantidad o duración conservando la nota).
- `diary.set` y `diary.delete`.

Cada operación lleva `op_id` global, `device_id`, un sello lógico `{wall_ms, counter}` y su carga. El anfitrión sólo aplica una vez cada `op_id`: reenviar una operación es seguro.

### Orden y reconciliación actual

1. El anfitrión guarda las operaciones aplicadas en `sync_ops` con un número `seq` creciente. Ese orden es la verdad canónica.
2. Las operaciones nuevas de una misma petición se ordenan por `(stamp.wall_ms, stamp.counter, device_id, op_id)` antes de aplicarse. Las peticiones posteriores se añaden al final del registro.
3. Android envía su outbox, recibe el registro completo desde `seq = 0` y **reconstruye** sus tablas de datos reproduciendo ese registro en orden. Después vacía la outbox. Así un `log.add` propio no se cuenta dos veces y dos dispositivos convergent al mismo estado.
4. El campo `cursor` existe en el contrato y el anfitrión puede devolver sólo los cambios posteriores, pero el cliente Android todavía pide siempre el registro completo. El cursor se podrá usar para optimizar cuando el registro crezca.
5. Un `cursor` inválido o posterior al máximo hace que el anfitrión devuelva todo el registro y marque `full_snapshot_required = true`.
6. Archivar es un `habit.upsert` con `archived: true`; restaurar es el mismo upsert con `archived: false`. `habit.delete` elimina el hábito y sus registros, y permanece en el registro como tombstone para que el borrado se replique.

## Superficie HTTPS del anfitrión

- `GET /api/ping` → `{protocol, server_id, name, requires_pairing}`.
- `POST /api/pair` con `{code, device_id}` → `{token, server_id}`. El anfitrión compara el código con el guardado y entrega el token estable de esa instalación.
- `POST /api/sync` con cabecera `X-Astronium-Token` y un `SyncRequest` → `SyncResponse`.
- `POST /api/photo/{sha256}` con el JPEG crudo y `X-Astronium-Token` → guarda la foto si su SHA-256 coincide.
- `GET /api/photo/{sha256}` con el mismo token → devuelve el JPEG por contenido.

El anfitrión escucha en `0.0.0.0:39731` con TLS. El código y el token viven en su tabla `meta`; el código se puede rotar desde la pantalla Dispositivos. El emulador de Android puede usar `https://10.0.2.2:39731`.

### Certificado propio y huella fijada

En la primera petición Android usa `GET /api/ping` con verificación de cadena permisiva sólo para leer el certificado hoja del servidor; no envía token ni datos. Calcula su SHA-256 y lo compara con el **código de seguridad TLS** que muestra el escritorio: los primeros 16 caracteres hexadecimales de la huella, en cuatro grupos de cuatro,
por ejemplo `493F 3171 33D2 43AF`. Si coincide, `POST /api/pair` se hace ya con una conexión fijada y se guarda el SHA-256 completo (64 hex) junto al token.

El certificado X.509 es autofirmado, válido para los nombres `localhost`, `127.0.0.1`, `10.0.2.2` y las direcciones IPv4 locales detectadas, y se guarda como `lan-cert.pem` y `lan-key.pem` junto a la base. Se reutiliza en los siguientes arranques. Android comprueba que el certificado hoja tenga exactamente el SHA-256 fijado y siga vigente; cualquier otro certificado (aunque sea de una CA del sistema) se rechaza. Esto autentica al anfitrión y cifra el token, el journal y las fotos en tránsito.

Una base que tenía guardada una dirección `http://` se migra a `https://` y se le borran token y preferencias de vínculo: hay que volver a emparejar para confirmar el código TLS. La dirección y el código TLS no se descubren solos todavía.

`diary.set` incluye un `photo_ids` opcional con hashes SHA-256. Las fotos se suben antes de la ronda de sincronización y el cliente descarga las que falten después de reconstruir su estado. El contenido se direcciona por hash y se guarda como `<hash>.jpg` en `photos/`, junto a la base de datos.

Las copias JSON pueden incluir un arreglo `photos` con `{hash, mime: "image/jpeg", data}`. `data` es base64 estándar del JPEG y su SHA-256 debe coincidir con `hash`; un archivo antiguo sin ese arreglo sigue siendo válido.

La **copia cifrada manual** es un sobre separado: `format: "astronium-encrypted-backup"`, `version: 1`, `kdf: "PBKDF2-HMAC-SHA256"`, `iterations` (210000 al exportar), `salt` (16 bytes en base64), `cipher: "AES-256-GCM"`, `nonce` (12 bytes en base64) y `ciphertext` (base64 de ciphertext y etiqueta GCM). El texto plano es el JSON `astronium-backup` UTF-8 completo y la AAD fija es `astronium-encrypted-backup:v1`. Las copias automáticas no se cifran.

## Dónde está implementado

- Rust: `desktop/crates/astronium-protocol/` (tipos wire), `astronium-store` (journal, migración a UUID, aplicación de operaciones) y `astronium-desktop/src/sync_server.rs` (HTTPS, certificado, emparejamiento y orden).
- Android: `data/SyncJournal.kt` (outbox y replay), `data/SyncApi.kt` (HTTPS con certificado fijado), `AppController.kt` (orquestación en segundo plano) y el diálogo Dispositivos.
- El cifrado de copias está en `astronium-protocol/src/backup_crypto.rs` y `astronium-desktop/src/backup_ops.rs` (Rust) y en `data/BackupCrypto.kt` y `AppController.kt` (Android).
- Ambos clientes migraron los hábitos a UUID estables. Los datos de ejemplo usan UUID deterministas para que un primer emparejamiento no duplique hábitos.

## Pruebas

- Rust: tipos de protocolo contra `examples.json`; `log.add` exactamente una vez; idempotencia del anfitrión; receptor y emisor; prueba del servidor de sincronización y de que la identidad TLS se reutiliza con el mismo código de seguridad; cifrado de copias (ida y vuelta, contraseña incorrecta/alteración y contraseña corta).
- Android: `SyncJournalTest` comprueba que la reconstrucción desde operaciones conserva estado y que las ediciones locales generan las operaciones correctas. `BackupCryptoTest` descifra un vector creado por Rust y rechaza contraseña/alteración incorrectas. `SyncTlsTest` comprueba el código de seguridad, la huella y el rechazo de `http://`.
- `LiveSyncTest` (optativo, con `ASTRONIUM_LIVE_CODE` y `ASTRONIUM_LIVE_SECURITY_CODE`) se ejecutó contra el anfitrión Rust real por HTTPS: rechazó `http://` y un código TLS incorrecto, luego emparejó, recibió el registro y envió un hábito nuevo que apareció en la base del escritorio.

## Límites conocidos

- Hay que escribir la dirección y el código de seguridad TLS.
- La lista de dispositivos emparejados y la revocación del token no están en la interfaz.
- Cada sincronización reproduce el registro completo.

El alcance general está en [`docs/04-arquitectura-y-flujos.md`](../docs/04-arquitectura-y-flujos.md) y la implementación en [`docs/07-sincronizacion-local.md`](../docs/07-sincronizacion-local.md).

Las copias usan el mismo formato en Rust y Android; el detalle de la interfaz, la retención y la verificación está en [`docs/08-copias-de-seguridad.md`](../docs/08-copias-de-seguridad.md). El cifrado manual se describe en [`docs/16-cifrado-de-copias.md`](../docs/16-cifrado-de-copias.md).
