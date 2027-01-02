# Revisión de los 13 puntos de calidad

Revisión hecha el 30 de diciembre de 2026 sobre el estado que se publica como Astronium 1.0.0. La lista anterior tenía 12 puntos; esta añade el punto 13 sobre el README y el historial de commits. Las correcciones de esta pasada se publicaron en la misma release 1.0.0, con binarios y hashes nuevos.

Los últimos ajustes de calendario, arranque vacío y capturas están en [`46-ajustes-de-arranque-y-calendario.md`](46-ajustes-de-arranque-y-calendario.md).

| # | Punto | Estado | Evidencia |
| --- | --- | --- | --- |
| 1 | Código optimizado | Cumple | El escritorio es Rust real (`desktop/Cargo.toml` y `desktop/crates/*/src/*.rs`); Android es Kotlin + Compose con `AndroidManifest.xml` y APK. El release de escritorio usa LTO fina, una unidad de código y `strip`; el anfitrión LAN despierta la interfaz solo cuando cambian los datos. |
| 2 | Código depurado | Cumple | No hay marcadores de tareas pendientes, palabras de depurador, macros de depuración ni puntos de interrupción en los archivos de texto del repositorio. No se versionan registros, cachés de Gradle o Kotlin, carpetas temporales, archivos de cambio de editor ni copias de respaldo. Las que existían en el árbol de trabajo se borraron antes del commit. |
| 3 | Datos sensibles limpios | Cumple | Se quitaron las rutas de usuario de README y `docs/07-sincronizacion-local.md`, y el número de Yape que aparecía como texto en el README y en Ajustes. Ahora el apoyo se muestra solo con Ko-fi y el QR de Yape. No hay correos, tokens, claves privadas, contraseñas ni secretos incrustados. |
| 4 | Autoría actualizada | Cumple | README, `LICENSE`, `Cargo.toml` (`authors`, `repository`), `android/app/build.gradle.kts` (`BuildConfig.AUTHOR`) y el metadato del manifiesto identifican a eddydktslorp y enlazan con `https://github.com/eddydktslorp`. |
| 5 | Apoyo en Ajustes | Cumple | Ajustes de Android y de escritorio incluyen Ko-fi (`https://ko-fi.com/eddydktslorp`) y un QR de Yape. No está solo en la documentación. La captura de escritorio está en `screenshots/07-escritorio-apoyo-y-actualizador.png`. |
| 6 | Licencia no comercial | Cumple | `LICENSE` es la Licencia No Comercial de Astronium 1.0: uso personal, educativo, de investigación o benéfico con atribución, sin venta ni uso comercial. `Cargo.toml` la referencia con `LicenseRef-Astronium-NonCommercial-1.0`. No es GPL, MIT ni AGPL. |
| 7 | Diseño Studio | Cumple | Android declara `StudioTheme` y `StudioProvider`; escritorio muestra «Diseño Studio · StudioTheme · studio-ui» en Ajustes. `design/studio/studio.css` define tokens `--studio-*`, `[data-studio="astronium"]` y `.studio-ui`. |
| 8 | Última release | Cumple | La release pública [v1.0.0](https://github.com/eddydktslorp/Astronium/releases/tag/v1.0.0) es la más reciente. Contiene el ejecutable de Windows, el APK y `SHA256SUMS.txt`; la versión del workspace y de Android es 1.0.0. |
| 9 | Recursos base | Cumple | Están README, `LICENSE`, configuraciones de build, iconos, ilustraciones empaquetadas, capturas, pruebas Rust y Android, y `docs/` con las notas de arquitectura y verificación. No hay flujo de CI. |
| 10 | Imágenes de uso o presentación | Cumple | `screenshots/` contiene siete capturas de uso real enlazadas desde la galería del README: cuatro de escritorio y tres de Android. Las de escritorio se repitieron con la 1.0.0 para que se vea la interfaz actual. No son iconos, logos ni pantallas de bienvenida. |
| 11 | Actualizador integrado | Cumple | Ajustes ofrece «Buscar actualizaciones». Escritorio usa `self_update` 1.4.0 contra GitHub Releases; Android lee la API de GitHub, descarga el APK por HTTPS, valida el SHA-256 y abre el instalador mediante FileProvider. |
| 12 | Marca de autoría en la app | Cumple | Al final de la sección de apoyo en Ajustes de ambos clientes aparece «Por eddydktslorp», clicable a `https://github.com/eddydktslorp`. Es texto de interfaz versionado, no un metadato ni una cadena oculta. |
| 13 | README y commits con voz propia | Cumple | El README empieza por qué hace la app, trae un inicio rápido copiable, un bloque de límites y licencia, y evita el eslogan y el relleno. El historial público está comprimido en un único commit inicial con prefijo Conventional, cuerpo de más de 30 caracteres y asunto de menos de 72; las mejoras se terminaron antes de publicar la 1.0.0. Véase `docs/45-convenciones-de-commits.md`. |

## Comprobaciones ejecutadas

- `cargo test --workspace` → 45 pruebas, 0 fallos (actualizado el 1 de enero de 2027).
- `.\gradlew.bat assembleDebug testDebugUnitTest` con JDK 21 y SDK Android → 48 pruebas, 0 fallos y 1 omitida; APK y escritorio compilados.
- El release de escritorio se abrió con `APPDATA` normal y una captura automática: código de salida 0, stdout y stderr vacíos.
- `git ls-files` no incluye archivos `.log`, carpetas `.gradle`, `.kotlin`, `target` ni capturas temporales. Las capturas de uso están en `screenshots/` y las de revisión en `design/review/`.
- Después de publicar, `https://api.github.com/repos/eddydktslorp/Astronium/releases/latest` devuelve `tag_name: v1.0.0` y los dos binarios y el archivo de hashes con tamaño coincidente con los locales.
- Los hashes vigentes están en `artifacts/SHA256SUMS.txt`. Cualquier cifra de una nota anterior se reemplazó cuando se reconstruyeron los binarios.

## Lo que no cubre esta revisión

- El APK sigue firmado con clave de depuración; no hay firma de publicación de Android ni certificado Authenticode para Windows. Queda declarado en el README.
- La búsqueda de actualizaciones con una versión superior real no se probó contra una release futura: no existe todavía. Se verificó la consulta pública, el parseo de `v1.0.0`, la coincidencia de versión y las pruebas del comparador/lector. En escritorio la instalación la hace `self_update`, cuya ruta de reemplazo no se ensayó contra un binario nuevo.
- No se probó la cámara ni el escaneo QR en un teléfono físico en esta pasada; sí hay pruebas de la UI y capturas de emulador de pasadas anteriores.
- La app no es multiusuario y no hay servidor público: la sincronización es solo de red local.
