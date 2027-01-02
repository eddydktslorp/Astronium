# Revisión de los 22 criterios vigentes

Comprobación hecha el 1 de enero de 2027 con la lista ampliada de `dakota-helper/docs/criterios-proyectos-eddydktslorp.md`. La autoauditoría local de Dakota Helper marca **22 cumplidos y 0 pendientes** para Astronium. No se creó una versión nueva: los binarios nuevos sustituyen a los de la release pública 1.0.0.

La revisión posterior de la guía aclaró qué proyecto necesita cada plataforma, cómo se leen los estados y que el apoyo del README va al final en una sección breve. No cambia el alcance funcional de Astronium; sí obliga a recolocar el apoyo y las capturas del README. Esta versión ya sigue ese orden.

| # | Punto | Estado | Evidencia |
| --- | --- | --- | --- |
| 1 | Código optimizado | Cumple | Escritorio en Rust (`desktop/Cargo.toml`, 12 archivos `.rs`); Android en Kotlin + Compose con manifiesto y APK. El perfil release usa LTO fina, una unidad de código y `strip`. |
| 2 | Higiene del repositorio y del código | Cumple | 133 archivos de texto revisados: sin marcas de tareas pendientes, restos de depuración, copias de respaldo ni carpetas generadas versionadas. |
| 3 | Privacidad y datos sensibles | Cumple | Sin rutas de usuario, correos, teléfonos, tokens ni secretos en el texto rastreado. El número de Yape se quitó del README y de Ajustes; solo queda el QR. |
| 4 | Autoría en documentación y configuración | Cumple | README, `LICENSE`, `Cargo.toml`, `build.gradle.kts` y el manifiesto Android reconocen a eddydktslorp. |
| 5 | Apoyo dentro de la app | Cumple | Ajustes de ambos clientes muestran Ko-fi y el QR de Yape, con botón **Descargar QR**. Escritorio lo guarda en Descargas (probado con un directorio temporal); Android abre el selector de documentos del sistema. La captura publicada enseña el botón. |
| 6 | Licencia no comercial con atribución y año vigente | Cumple | `LICENSE` es la Licencia No Comercial de Astronium 1.0 con atribución y aviso de copyright de 2027. `Cargo.toml` usa `LicenseRef-Astronium-NonCommercial-1.0`; no es GPL, MIT ni AGPL. |
| 7 | Sistema de diseño Studio explícito | Cumple | `StudioTheme` y `StudioProvider` en Android, tokens `--studio-*` y `[data-studio="astronium"]` en `design/studio/studio.css`; Ajustes de escritorio muestra «Diseño Studio · StudioTheme · studio-ui». |
| 8 | Última release pública y coherente | Cumple | La release pública `v1.0.0` es la última, no es borrador ni preliminar; Cargo y Android declaran 1.0.0. Se reemplazaron el ejecutable, el APK y las sumas en la misma release. |
| 9 | Recursos base y extras | Cumple | README, licencia, configuraciones de build, iconos, ilustraciones y capturas versionados; 45 notas en `docs/`; 45 pruebas Rust y 48 Android. |
| 10 | Capturas de uso reales | Cumple | `screenshots/` contiene siete capturas de la app en ejecución enlazadas desde el README. La de Ajustes de escritorio se repitió con la 1.0.0 y el botón de descarga. No muestran teléfonos ni datos personales. |
| 11 | Actualizador integrado | Cumple | «Buscar actualizaciones» consulta GitHub Releases y avisa; «Instalar actualización» descarga solo después de la confirmación humana. Escritorio usa `self_update` 1.4.0; Android descarga el APK por HTTPS, valida su SHA-256 y abre el instalador de FileProvider. |
| 12 | Marca de autoría dentro de la app | Cumple | Al final de Ajustes, debajo del apoyo, aparece «Por eddydktslorp» clicable a `https://github.com/eddydktslorp` en ambos clientes. |
| 13 | README claro, honesto y con voz propia | Cumple | Explica qué hace y para quién, seguido de descarga, inicio rápido, requisitos reales, guías de compilación, capturas, uso, límites, datos, verificación, documentación, autoría/licencia y una única línea de apoyo al final. Sin eslóganes ni relleno. |
| 14 | Commits legibles y trazables | Cumple | Historial con Conventional Commits, asunto corto en imperativo y cuerpo que explica el motivo; el árbol queda limpio. |
| 15 | Datos persistentes y migraciones seguras | Cumple | SQLite en escritorio y Room/SQLite en Android; datos fuera de la carpeta de recursos, copias e importación, cola local persistente. Android migra a la versión 10 para `entity_versions`. |
| 16 | Sincronización fiable | Cumple | LWW por `(wall_ms, counter, device_id, op_id)`, empate determinista, versión conservada tras borrado, operaciones idempotentes, estado canónico, `ETag`/`GET` condicional, cola local y estado de conexión. Detalle en [`47-sincronizacion-lww-y-etag.md`](47-sincronizacion-lww-y-etag.md). |
| 17 | Control de cambios entrantes y notificaciones | Cumple | La revisión automática detecta política de cambios entrantes, acciones de guardar y descartar y el permiso de notificaciones en el código; la app usa notificaciones con permiso. |
| 18 | Autoarranque y segundo plano con límites honestos | Cumple | Escritorio incluye «Inicio automático» en Ajustes, desactivado por defecto, mediante el registro de Windows; se documenta que no queda en segundo plano. Android ya tenía el receptor de reinicio de recordatorios. |
| 19 | Interfaz usable, accesible y coherente | Cumple | Los diálogos usan portal, área desplazable y controles táctiles; hay 73 marcas de accesibilidad en 9 archivos, y las gráficas y celdas exponen descripción. |
| 20 | Código legible y convenciones seguras | Cumple | Componentes y nombres en español coherentes; fechas locales `YYYY-MM-DD`; sin `toISOString()` ni mensajes de depuración en la interfaz revisada. |
| 21 | Pruebas reales y documentación honesta | Cumple | `cargo test --workspace` (45, 0 fallos), Android (48, 0 fallos, 1 omitida) y builds. Se abrió el ejecutable release; las limitaciones de dispositivo físico y firma están escritas. |
| 22 | Cierre y publicación reproducible | Cumple | Fuentes, pruebas, documentación, artefactos, SHA-256, tag, main y release se actualizaron y verificaron; los tres activos publicados se confrontaron con los locales. |

## Comprobaciones

- Autoauditoría de Dakota Helper: **22 pass, 0 fail, 0 pendientes**.
- `cargo test --workspace`: **45 pruebas, 0 fallos**.
- `gradlew.bat testDebugUnitTest`: **48 pruebas, 0 fallos, 1 omitida** (`LiveSyncTest`, necesita el anfitrión encendido).
- `gradlew.bat compileDebugKotlin`, `cargo check --workspace --tests`, `cargo build --release` y `assembleDebug`: correctos.
- La release 1.0.0 se consultó por la API de GitHub: etiqueta, commit, tres activos, tamaños y SHA-256 coinciden con los archivos locales.

## Límites

- El APK conserva la firma de depuración; no hay certificado de publicación de Android ni firma Authenticode para Windows.
- La actualización con una versión superior real no se puede ensayar hasta que exista esa versión. Las pruebas cubren la consulta a GitHub, el parseo y la comparación de versiones.
- La sincronización es solo de red local. No hay servidor público, cuentas ni relé.
- La descarga del QR en Android se comprobó mediante compilación y revisión del flujo del selector de documentos; no se probó en un teléfono físico en esta pasada.
- La autoauditoría es estática en varios puntos (por ejemplo, arranque real y accesibilidad); no sustituye las pruebas indicadas arriba.
