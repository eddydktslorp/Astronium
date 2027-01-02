# Calidad Dakota Helper · Astronium 1.0.0

La revisión final de la 1.0.0 corrige las ausencias señaladas por los doce puntos de calidad de Dakota Helper. El punto de partida fue un corte preliminar que ya resolvía el arranque y el rendimiento; este documento deja la evidencia y los límites de la versión publicada.

## Cotejo punto por punto

| # | Punto | Evidencia en Astronium 1.0.0 |
| --- | --- | --- |
| 1 | Optimizado | Release Rust con `lto = "thin"`, `codegen-units = 1`, `strip = true`; el anfitrión LAN despierta la UI solo ante cambios y los temporizadores usan el mínimo necesario. El APK es debug, no minificado: es el build de prueba declarado. |
| 2 | Depurado | Sin marcadores de tareas pendientes ni de atajos, macros o puntos de interrupción de depurador en fuentes del proyecto. Sin carpetas de dependencias o cachés de pruebas, carpetas temporales, copias con extensiones de respaldo, archivos de intercambio de editores ni metadatos del explorador de Windows en la entrega. Se retiran los registros de depuración locales y las cachés de Gradle/Kotlin antes de publicar. |
| 3 | Privacidad | Sin rutas personales, correos, teléfonos, tokens, contraseñas ni claves privadas en el código o la documentación. Android no permite tráfico en claro ni copias automáticas del sistema; LAN por HTTPS con huella fijada. Sin cuentas, anuncios ni telemetría. El actualizador solo hace GET a la API pública de GitHub Releases. |
| 4 | Autoría | README, `LICENSE`, `Cargo.toml` (`authors`, `repository`) y Android (`BuildConfig.AUTHOR`, metadato del manifiesto) identifican a **eddydktslorp** y enlazan a `https://github.com/eddydktslorp`. |
| 5 | Apoyo | En Ajustes de Android y de escritorio, Ko-fi abre `https://ko-fi.com/eddydktslorp`; Yape muestra su QR para escanear. Enlaces externos, opcionales y sin gestión de dinero dentro de la app. |
| 6 | Licencia | [`LICENSE`](../LICENSE): **Licencia No Comercial de Astronium 1.0**, copyright de eddydktslorp, atribución y enlace obligatorios, sin reventa ni uso comercial. `Cargo.toml` la referencia con `LicenseRef-Astronium-NonCommercial-1.0`. |
| 7 | Diseño (Studio) | Señales reales: `object StudioTheme` y `StudioProvider` en Android; la etiqueta «Diseño Studio · StudioTheme · studio-ui» en Ajustes de escritorio; `--studio-*`, `[data-studio="astronium"]` y `.studio-ui` en [`design/studio/studio.css`](../design/studio/studio.css). |
| 8 | Release | Release pública de GitHub [v1.0.0](https://github.com/eddydktslorp/Astronium/releases/tag/v1.0.0) con ejecutable Windows, APK Android y hashes. Los mismos archivos están en `artifacts/`. |
| 9 | Recursos | README, licencia, configuración de build, fuentes e ilustraciones empaquetadas. Las pantallas no necesitan CDN ni conexión. La carpeta [`screenshots/`](../screenshots/) reúne imágenes de uso. |
| 10 | Imágenes | Siete capturas reales en [`screenshots/`](../screenshots/): cuatro de escritorio (incluida la nueva sección de apoyo) y tres de Android, enlazadas en la galería del README. No son iconos, sellos ni capturas de pantalla completa del navegador. |
| 11 | Actualizador | Actualizador funcional, no un simple enlace: escritorio usa `self_update` 1.4.0 contra GitHub Releases, descarga el ejecutable oficial, valida SHA-256 y se reemplaza; Android consulta la API de GitHub, descarga el APK por HTTPS, valida su SHA-256 y abre el instalador del sistema mediante FileProvider. Ambos muestran estado y errores en Ajustes. |
| 12 | Marca app | «Por eddydktslorp» en Ajustes de ambos clientes, como enlace a GitHub y en código versionado. Icono propio en APK (adaptativo), ventana y ejecutable de Windows; nombre, versión y autores coincidentes. |

## Actualizador: qué hace exactamente

### Escritorio

- `desktop/crates/astronium-desktop/Cargo.toml` incluye `self_update = 1.4.0` con `github`, `reqwest`, `native-tls`, `archive-tar` y `compression-tar-gz`; en Windows el actualizador usa Schannel y no interfiere con el proveedor rustls del anfitrión LAN.
- `start_desktop_update` usa el backend GitHub con propietario `eddydktslorp`, repositorio `Astronium`, versión actual de `CARGO_PKG_VERSION`, objetivo `windows-x64` y activo `astronium-desktop`.
- La búsqueda y descarga suceden fuera del hilo de interfaz. El resultado se devuelve por un `Arc<Mutex<…>>` y despierta egui; `draw_update_section` muestra «Ya tienes la última versión», la versión instalada o el error.
- Si se actualizó, el ejecutable se reemplaza; la app pide cerrar y volver a abrir. No se ejecuta un segundo proceso ni se pide permiso de administrador.

### Android

- `data/AppUpdater.kt` lee `https://api.github.com/repos/eddydktslorp/Astronium/releases/latest` con User-Agent propio; elige el APK, extrae `${version}`, URL HTTPS y el digest SHA-256 que publica GitHub.
- `downloadVerified` descarga a `cacheDir/updates`, valida el SHA-256 y solo entonces renombra el `.part` final. Un hash incorrecto se rechaza y no se ofrece instalar.
- `installApk` usa FileProvider (`${applicationId}.fileprovider`); si Android exige autorizar apps desconocidas, se abre la pantalla del permiso y se explica. El APK conserva la clave de depuración, así que las versiones futuras deben firmarse con la misma clave.
- Los estados «comprobando», «descarga disponible», «descargando», «listo para instalar» y los errores se muestran en Ajustes; la acción no se dispara sola al abrir la app.

## Otras correcciones de la 1.0.0

- La licencia pasa de GPL-3.0-or-later a la licencia no comercial con atribución.
- Se sanean las rutas de ejemplo de README y `docs/07-sincronizacion-local.md`.
- Se retira el texto «open source» incompatible con una licencia no comercial; ahora se dice «código a la vista».
- Ajustes Android tiene ahora una columna desplazable para que las secciones nuevas no queden cortadas.
- Se añade una prueba Robolectric del lector de releases y de la comparación de versiones del actualizador Android.

## Verificación

- **Rust:** `cargo test --workspace` → `45 pruebas, 0 fallos`. Incluye las regresiones de sincronización LWW, copias y recordatorios.
- **Android:** `./gradlew.bat testDebugUnitTest` → `48 pruebas, 0 fallos, 1 omitida`; el omitido es `LiveSyncTest`, que exige el anfitrión LAN encendido. `AppUpdaterTest` pasa con Robolectric.
- **Compilación:** `cargo build --release -p astronium-desktop` y `./gradlew.bat assembleDebug` terminan correctamente.
- **Versiones:** el APK compilado declara `versionCode=2`, `versionName=1.0.0` (verificado con `aapt2 dump badging`); las propiedades del `.exe` declaran 1.0.0.0. El APK contiene `mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` y `drawable/ic_launcher_foreground.xml`; el `.exe` conserva el icono incrustado y el subsistema GUI.
- **Arranque release:** en Windows, lanzado con un `ASTRONIUM_DATA_DIR` nuevo y aislando la pantalla con `EFRAME_SCREENSHOT_TO`, sale con código 0, stdout y stderr vacíos y muestra la portada vacía, sin hábitos de ejemplo. Con el `APPDATA` normal, crea/reutiliza la base y muestra el banner de ubicación si la carpeta habitual no es escribible. La consola negra no aparece; el arranque de la app es GUI.
- **Artefactos v1.0.0:**
  - `astronium-desktop-1.0.0-windows-x64.exe`: 18 692 608 bytes, SHA-256 `66294370f7de5ff0e443051463ce37dcbb4e9c4a340970f27e45c2bd87ddebbf`.
  - `astronium-1.0.0-android-debug.apk`: 19 142 251 bytes, SHA-256 `032413b99f79a21923af6c0775a5de7cce4eb9e925326cf188bf65f553079aa1`.
  - `artifacts/SHA256SUMS.txt` regenerado con ambos.
  - Los dos binarios se reconstruyeron después de quitar el eslogan y el pie sobre inteligencia artificial, vaciar el arranque, corregir los días, usar el mes en curso y retirar el número de Yape de los textos. En la revisión de 22 criterios se reemplazaron una última vez por los binarios con LWW y ETag, descarga del QR y actualizador en dos pasos, sin cambiar la versión 1.0.0. Las capturas de escritorio se repitieron con la interfaz corregida.

## Límites honestos

- El APK sigue siendo **debug**, firmado con la clave de depuración; no hay build de release de Android ni firma de código de Authenticode para Windows.
- El actualizador pide reiniciar/reinstalar: no es una actualización silenciosa en segundo plano. Android necesita el permiso de «instalar apps desconocidas» la primera vez.
- El apoyo es externo: Ko-fi se abre en el navegador y Yape solo muestra un QR para pagar desde la app del banco. Astronium no gestiona dinero, cuentas ni compras.
- Las capturas de la galería proceden de sesiones reales. La nueva sección de Ajustes de escritorio está capturada; la de Android se verificó por compilación y pruebas, no tiene captura propia todavía.

## Archivos principales

- `android/app/src/main/java/app/astronium/mobile/data/AppUpdater.kt`, `AppController.kt`, `ui/components/AstroDialogs.kt`, `ui/settings/SupportLinks.kt`, `ui/theme/AstroTheme.kt`, `AndroidManifest.xml`, `res/xml/file_paths.xml`.
- `desktop/crates/astronium-desktop/src/main.rs` (`start_desktop_update`, `draw_update_section`), `desktop/crates/astronium-desktop/src/settings_support.rs`, `desktop/crates/astronium-desktop/Cargo.toml`.
- `desktop/crates/astronium-desktop/build.rs` y `assets/astronium.ico` (icono del ejecutable), `android/app/src/main/res/drawable/ic_launcher_foreground.xml` (icono de APK).
- `LICENSE`, `screenshots/`, `design/studio/`.
