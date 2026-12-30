# Calidad del corte preliminar de Astronium 1.0.0

> **Nota histórica:** este documento describe el primer corte de la 1.0.0, que no es la versión final publicada. La revisión final de la 1.0.0 cambió la licencia a la Licencia No Comercial de Astronium 1.0, añadió actualizador y enlaces de apoyo, y se documenta en [43-calidad-dakota-helper-1.0.0.md](43-calidad-dakota-helper-1.0.0.md). Las referencias a GPL y los hashes de abajo son históricos.

Este corte de Astronium 1.0.0 corrige el arranque en equipos donde la carpeta de datos habitual no es escribible, reduce el trabajo periódico del escritorio, endurece la configuración de privacidad de Android y añade los elementos de identidad y distribución que faltaban.

## Arranque y ubicación de los datos

El ejecutable mostraba una consola negra y el aviso «no se pudo abrir la base de datos … Se usará memoria» cuando Rust no podía crear `%APPDATA%\Astronium`. La app abría una base en memoria y los datos se perdían al cerrar.

Ahora

- **El release de Windows no abre consola.** La primera línea de `desktop/crates/astronium-desktop/src/main.rs` añade `windows_subsystem = "windows"` solo en release de Windows (`not(debug_assertions)`, `not(test)`). Los builds debug y las pruebas conservan la consola para diagnóstico.
- **Si la carpeta habitual falla, se guarda en una ubicación accesible y se avisa en la propia interfaz.** `open_app_storage` prueba, en orden: `ASTRONIUM_DATA_DIR` (si se define); `%APPDATA%\Astronium`, `%LOCALAPPDATA%\Astronium`, `Documentos\Astronium Datos` y `AstroniumDatos` junto al ejecutable o al directorio actual. La primera ruta escribible gana y `astronium.db` queda allí.
- **Nunca se elige una base existente antes que otra preferida sin motivo.** Primero se respeta la ubicación explícita; si no se indicó, se reutiliza la primera base existente encontrada. Así una base del fallback no sustituye silenciosamente a la ubicación habitual. Si una base existente no se puede abrir, la sesión queda en memoria con un aviso que pide exportar una copia, en vez de crear otra base vacía.
- **Un banner explica el fallback.** Indica la carpeta que se está usando y que los próximos inicios la reutilizarán. No aparece cuando se usa la carpeta preferida.
- El fallback de Documentos se llama `Astronium Datos`, no `Astronium`, para no confundirlo con una carpeta de código del mismo nombre en Windows (donde los nombres no distinguen mayúsculas).

## Rendimiento del escritorio

- El anfitrión LAN notificaba a la interfaz cada 800 ms aunque no pasara nada. Ahora `HostServer::start_with_wakeup` recibe una función de despertar; tras aplicar operaciones que cambian la generación de datos llama a `egui::Context::request_repaint()` y la ventana se redibuja solo entonces.
- La UI ya no refresca por un temporizador de 800 ms. Programa el siguiente despertar con el tiempo que falta para los recordatorios (20 s) y las copias automáticas (30 s); si no hay ninguno, permanece inactiva hasta una interacción o una sincronización.
- El perfil `release` del workspace usa `lto = "thin"`, `codegen-units = 1` y `strip = true`: el ejecutable de Windows reduce su tamaño y el enlazado sacrifica algo de tiempo de compilación para producir código más compacto.
- El repositorio mantiene la base SQLite en WAL y consultas parametrizadas; no se ha cambiado el esquema ni el protocolo de sincronización.

## Privacidad y plataforma

- `android/app/src/main/AndroidManifest.xml` declara `android:allowBackup="false"` para que las copias de seguridad del sistema no suban la base local. La sincronización LAN por HTTPS sigue siendo la vía explícita para mover datos.
- Se eliminó `android:usesCleartextTraffic="true"`. La app ya normaliza direcciones `http://` a `https://`; el cliente exige el certificado fijado y no necesita tráfico en claro.
- No hay anuncios, cuentas, telemetría, análisis remoto ni servidores propios. La única red que usa la app es la sincronización LAN que la persona inicia.

## Identidad, licencia y distribución

- Se añadió `LICENSE` con el texto completo de **GNU GPL v3.0 o posterior** (`GPL-3.0-or-later`), coherente con `license.workspace = true` en los crates Rust.
- Icono propio (estrella dorada y hojas sobre verde profundo) en `desktop/crates/astronium-desktop/assets/`: PNG de 256 y 1024 px e ICO multirresolución con 16, 24, 32, 48, 64, 128 y 256 px.
- `main.rs` carga el PNG como icono de la ventana (`ViewportBuilder::with_icon`). `build.rs` usa `winresource` para incrustar el ICO y los metadatos de producto en el `.exe` de Windows.
- La versión se elevó a **1.0.0** en el workspace Rust, el APK Android (nombre visible `1.0.0`, código de versión 1) y los textos de Acerca de.
- El código y los builds se publican en [github.com/eddydktslorp/Astronium](https://github.com/eddydktslorp/Astronium), con etiqueta y release [v1.0.0](https://github.com/eddydktslorp/Astronium/releases/tag/v1.0.0).

## Lista de calidad, punto por punto

| Punto | Situación en el corte preliminar |
| --- | --- |
| Optimizado | Release Rust con LTO fina, sin símbolos ni unidades de código paralelas; UI reactiva en vez de sondeo continuo. |
| Depurado | Builds debug con datos de ejemplo, consola y utilidades de captura; el APK publicado es `debug` firmado con la clave de depuración. |
| Privacidad | Local-first, sin cuentas ni telemetría; Android sin backups automáticos ni tráfico en claro; HTTPS con certificado fijado en la LAN. |
| Autoría | README con autoría y enlace al repositorio; licencia en `LICENSE`; metadatos del ejecutable. |
| Apoyo | En el corte preliminar no había enlaces de donación; la revisión final los añadió. |
| Licencia | El corte preliminar usaba GPL-3.0-or-later; la revisión final usa la Licencia No Comercial de Astronium 1.0. |
| Diseño | Sistema visual existente con cuatro atmósferas, tipografías propias, capturas de ambos clientes; icono de app nuevo para escritorio. |
| Release | Release de GitHub `v1.0.0` con ejecutable de Windows, APK de Android y hashes. |
| Recursos | Fuentes, ilustraciones y textos se empaquetan; no se necesita CDN ni conexión para la interfaz. |
| Imágenes | Icono (ICO/PNG) y capturas de revisión en `design/review/`; no hay banco de fotos de producto. |
| Actualizador | El corte preliminar no incluía actualizador; la revisión final lo añadió. No hay firma de código de Windows. |
| Marca app | Icono de ventana y del ejecutable, nombre y versión en Acerca de; sin instalador ni asociación de archivos. |

## Verificación

- `cargo test --workspace` (Rust): **43 pruebas, 0 fallos** (12 de core, 14 de escritorio, 6 de protocolo y 11 de tienda), incluidas las 42 anteriores y una prueba de regresión del aviso de ubicación de datos.
- `./gradlew.bat --no-daemon testDebugUnitTest` con JDK 21 y Android SDK 36: **46 pruebas, 0 fallos, 1 omitida** (la que necesita el anfitrión levantado); `assembleDebug` termina con versión `1.0.0`, código de versión 1.
- `cargo build --release -p astronium-desktop` con el icono/recursos incrustados. El encabezado PE del release es subsistema **2 (GUI)**; el del build debug sigue siendo 3 (consola). Las propiedades del ejecutable muestran versión `1.0.0.0`, nombre `Astronium`; el icono incrustado se extrajo y coincide con el de la app.
- **Arranque real con el `APPDATA` normal de este equipo**, donde Rust recibe permiso denegado al crear `AppData\Roaming\Astronium`: el release sale con código 0, no escribe nada en stdout/stderr, crea la base en `Documentos\Astronium Datos` y muestra el banner «UBICACIÓN DE LOS DATOS». La captura está en `design/review/desktop-0.1/38-arranque-carpeta-datos.png`; la app sigue operativa y la primera pantalla se ve completa. La prueba anterior con `ASTRONIUM_DATA_DIR` y `USERPROFILE` aislados también pasó (sin banner si la carpeta preferida es escribible).
- **Artefactos del corte preliminar (reemplazados en la publicación final):**
  - `astronium-desktop-1.0.0-windows-x64.exe`: 14,534,144 bytes, SHA-256 `ea24d28f56698bc17b86704f3ff95a27816086971c0fd606b372018a4d0eee01` (antes 31,489,865 bytes con el perfil antiguo).
  - `astronium-1.0.0-android-debug.apk`: 18,717,515 bytes, SHA-256 `13e0dafad5951598bd8fdbbd33b194648a2c574723d86150a539e111c57ce8fc`.
  - `artifacts/SHA256SUMS.txt` regenerado para ambos activos.

Las limitaciones que permanecen son intencionales o de alcance: no hay actualizador ni firma de código de Windows, el ejecutable de Windows es portable y el APK de Android se distribuye como debug firmado. Para producción de Android habría que crear una clave de release propia; el proyecto todavía no la incluye.

## Archivos relevantes

- `desktop/crates/astronium-desktop/src/main.rs`: `data_dir_candidates`, `open_app_storage`, `storage_notice_for`, banner y arranque sin consola.
- `desktop/crates/astronium-desktop/src/sync_server.rs`: `HostServer::start_with_wakeup`, despertar de la UI tras sincronizar.
- `desktop/crates/astronium-desktop/build.rs`, `desktop/crates/astronium-desktop/assets/astronium.ico`: recursos de Windows.
- `desktop/Cargo.toml`: perfil release y versión 1.0.0.
- `android/app/src/main/AndroidManifest.xml`: privacidad del manifiesto.
- `LICENSE`: el corte preliminar usaba GPL-3.0-or-later; la revisión final lo sustituyó por la Licencia No Comercial de Astronium 1.0.
- `artifacts/`: builds y `SHA256SUMS.txt`.
