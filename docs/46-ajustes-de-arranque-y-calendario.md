# Ajustes de arranque y calendario de Astronium 1.0.0

Correcciones aplicadas a la entrega 1.0.0 el 30 de diciembre de 2026. Los
activos de la release se volvieron a publicar con el mismo número de versión.

## Arranque sin hábitos de ejemplo

Escritorio y Android abren una base vacía cuando no hay datos guardados.
Antes, cualquier build de depuración sembraba hábitos de ejemplo; como el APK
publicado se compila en depuración, una instalación nueva aparecía con un mes
de registros inventados.

- En escritorio, `ASTRONIUM_DEMO=1` sigue sembrando datos de ejemplo para
  capturas y pruebas aisladas. Sin esa variable no se llama al sembrado.
- En Android, `MainActivity` crea el controlador con `seedDemo = false`. Las
  pruebas pueden pedir el sembrado explícitamente.
- Una base ya existente no se borra al actualizar: los datos son del usuario.

## Semana de lunes a domingo

Las tiras de Hoy y Diario, la tarjeta «Ritmo de la semana», el patrón semanal,
el mapa de constancia y los selectores de días fijos muestran la semana
calendario completa de lunes a domingo. En Diario y en la tarjeta semanal solo
se puede interactuar con hoy y los días pasados.

Las iniciales en español son **L, M, M, J, V, S, D**: martes y miércoles
comparten la M de miércoles. Se quitó la X que se usaba para miércoles.

La constancia semanal de la portada se calcula con los días transcurridos de
esa semana hasta hoy; el resto de los días se dibuja apagado.

## Cumplimiento del mes en curso

Las tarjetas de Hábitos (Android y escritorio) calculan el porcentaje desde el
día 1 del mes hasta hoy, no sobre una ventana fija de 30 días. En Progreso, el
porcentaje de la lista de hábitos usa los días del periodo seleccionado (7, 30
o 90). Los periodos de Progreso no son meses: siguen siendo ventanas de esos
días.

## Apoyo

La sección de apoyo del README conserva Ko-fi y el QR de Yape. El QR va sin
el nombre del titular. La app también muestra estas dos vías en Ajustes,
sin el número de Yape como texto.

## Verificación

- `cargo test --workspace` → 43 pruebas, 0 fallos.
- `.\gradlew.bat testDebugUnitTest` → 47 pruebas, 0 fallos y 1 omitida.
- `cargo build --release -p astronium-desktop` y `assembleDebug` correctos.
- Arranque aislado del release con `ASTRONIUM_DATA_DIR` nuevo, sin
  `ASTRONIUM_DEMO`: salida 0, stdout y stderr vacíos, portada con 0 hábitos y
  la semana L M M J V S D. Captura en
  `design/review/desktop-1.0/01-arranque-vacio.png`.
- Las capturas de escritorio de la galería (01, 02, 03 y 07) se repitieron con
  la interfaz corregida y versión 1.0.0. La de apoyo ya no muestra el número.

## Binarios reemplazados

- `astronium-desktop-1.0.0-windows-x64.exe`: 18 632 704 bytes,
  SHA-256 `dab06fd664634c72352674152059a304c0f266e517e499ba7f1a1ba067c8e5fe`.
- `astronium-1.0.0-android-debug.apk`: 19 142 251 bytes,
  SHA-256 `3a11df7794af00f8b5e663466af9eab521ef4e860d6393eeaf0754943d2f6978`.
- `artifacts/SHA256SUMS.txt` regenerado con ambos.

La firma de depuración del APK y la ausencia de certificado Authenticode no
cambian en esta pasada.
