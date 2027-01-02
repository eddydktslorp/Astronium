# Astronium · Android

Corte funcional. **Kotlin + Jetpack Compose + SQLite**, sin servicios externos ni cuentas; sincroniza por la red local con el escritorio Rust.

## Estado

La app compila como APK debug, pasa pruebas de lógica y de interfaz con Robolectric, y las pantallas se renderizan correctamente. Las capturas del corte están en [`../design/review/android-0.1/`](../design/review/android-0.1/).

### Qué ya funciona

- **Hoy:** progreso del día, racha de cada hábito, registro Sí/No con un toque, suma rápida en hábitos numéricos, **notas, hora y etiquetas por registro** en «Notas de hoy» («Detalles del registro»), barras de la semana, acceso al diario, **Deshacer** el último registro con su valor anterior y estado que se recalcula de inmediato. Solo aparecen los hábitos activos programados para hoy.
- **Hábitos:** lista real desde SQLite, porcentaje del mes en curso (día 1 a hoy), barra de cumplimiento, mejor racha y alta de hábito en un diálogo con modalidad Sí/No, cantidad, duración o escala; incluye **seis iconos y seis tonos** por hábito con propuestas según el modo, **días fijos de la semana o cupo flexible de 1 a 7 días por semana**, **dirección al menos o como máximo** en hábitos numéricos y, al editar, el **historial de frecuencia y objetivo**.
- **Gestión de hábitos:** editar el hábito conservando su historial (también icono y tono), **pausarlo y reanudarlo** desde la sección En pausa, archivarlo, restaurarlo desde Archivados, eliminarlo definitivamente con confirmación y **reordenar los activos** con Subir/Bajar.
- **Recordatorios:** varios avisos diarios por hábito, permiso de notificaciones, canal del sistema, acción «Marcar hecho» en hábitos Sí/No, **«Sumar paso»** en hábitos numéricos, **Posponer 10 min** como alarma única y reprogramación tras reinicio. En los días no programados no se muestra la notificación y, en un hábito con cupo semanal, se omite cuando sus días de la semana ya están cumplidos.
- **Accesibilidad de Progreso:** las gráficas de tendencia, dispersión y patrones por hora y cada celda del mapa de constancia exponen una descripción para lectores de pantalla.
- **Atmósferas curadas:** Selva (original), Amanecer (terracota y crema), Río (azul petróleo) y Noche (oscura). Se elige en Ajustes → Atmósfera, se guarda en preferencias locales y se aplica a toda la interfaz, incluida la tarjeta grande de Progreso.
- **Progreso:** periodos de 7, 30 y 90 días; índice de constancia; comparación con el periodo anterior; días activos; mejor racha; línea de tendencia; lecturas locales derivadas de reglas (tendencia semanal, días fuertes y flojos y hábito más constante); patrón semanal; distribución de hábitos numéricos por nivel de cumplimiento; dispersión de registros y patrones por hora del hábito numérico elegido; mapa de calor de cinco semanas; porcentaje y sparkline por hábito.
- **Diario:** semana navegable, página por día, edición de texto y etiquetas, búsqueda por texto/etiqueta, hasta tres fotos locales por página con selector del sistema, ilustración local, entradas anteriores y resumen mensual.
- **Dispositivos:** desde el icono de sincronización de Hoy se escanea el QR del portátil o se escribe la dirección `https://`, el código de 6 dígitos y el código de seguridad TLS, se vincula, se ve el estado y se lanzan sincronizaciones. El escaneo usa ZXing y el permiso de cámara es opcional: el flujo manual sigue disponible. Al terminar se reconstruyen los datos locales desde el registro de operaciones del anfitrión.
- **Ajustes:** acceso a Copias de seguridad y, solo en debug, restablecer los datos de ejemplo. Incluye **Movimiento** con «Normal» o «Reducir movimiento»; al reducirlo se desactiva el ripple de pulsación y la preferencia queda guardada. No modifica las animaciones del sistema. La columna se ha hecho desplazable para alojar **Actualizaciones**: «Comprobar actualización», «Descargar actualización» (APK oficial verificado con SHA-256) e «Instalar actualización» mediante FileProvider y el instalador del sistema. También muestra **Apoyo**: enlace a Ko-fi (`ko-fi.com/eddydktslorp`), QR de Yape y **Descargar QR**; además «Por eddydktslorp» y la señal «Diseño Studio · StudioTheme · studio-ui». **Inicio y copias**: un botón activa o desactiva la copia automática; el QR se guarda con el selector de documentos del sistema.
- **Copias de seguridad:** exportación JSON completa y ZIP con tres CSV mediante el selector de documentos; **exportación cifrada opcional con contraseña (AES-256-GCM)**; restauración con vista previa y confirmación; copia automática a una carpeta elegida por árbol SAF, con frecuencia de 6 h/día/semana y retención de 5/10/20 copias mientras la app está abierta. Las copias automáticas siguen siendo JSON legibles.
- **Persistencia:** SQLite local; la base está en la versión 10 con la tabla `entity_versions`. La app arranca vacía; los datos de ejemplo solo se cargan cuando una prueba los pide de forma explícita. La versión 1.0.0 usa `versionName` 1.0.0 y código de versión 2.
- **Privacidad:** `allowBackup="false"` evita copias automáticas del sistema y el manifiesto ya no permite tráfico en claro; la sincronización LAN usa HTTPS con certificado fijado. Sin cuentas, anuncios ni telemetría.
- **Journal y sync:** `uuid` estable por hábito, `outbox`, `applied_ops`, sellos lógicos, cliente HTTPS con token y certificado fijado. Una versión por entidad resuelve conflictos por último cambio y deja marca tras un borrado. El cliente guarda cursor y `ETag` para aceptar respuestas `304` y no reconstruir la base cuando nada cambió.

### Lo que todavía no está en este corte

La sincronización LAN funciona por HTTPS con un certificado propio y un código de seguridad TLS que se escribe a mano. La distribución por nivel de ambos clientes permite elegir el hábito numérico activo.

## Cómo compilar

Requisitos: JDK 21 y Android SDK con plataforma 36. El proyecto usa Gradle 8.14.3, AGP 8.13.0 y Kotlin 2.2.10.

```powershell
$env:JAVA_HOME = 'C:\ruta\al\jdk-21'
$env:ANDROID_HOME = 'C:\ruta\al\Android\Sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
.\gradlew.bat assembleDebug
```

APK resultante: `app/build/outputs/apk/debug/app-debug.apk`.

## Pruebas

```powershell
.\gradlew.bat testDebugUnitTest
```

- `StatsTest`: 12 pruebas de reglas de cumplimiento (al menos y como máximo), rachas, constancia, patrón semanal, histograma, mapa de calor y lecturas locales, con soporte de días fijos.
- `BackupCryptoTest`: 4 pruebas de cifrado/descifrado de copias, rechazo de contraseña incorrecta o datos alterados y descifrado del vector generado por Rust.
- `SyncJournalTest`: 11 pruebas de generación de operaciones, reconstrucción desde el registro, copia JSON/ZIP con fotos, gestión y orden de hábitos (incluidas la pausa, la programación, la dirección del objetivo, el cupo semanal y su historial), fotos del diario, `log.set` para restaurar o borrar un valor, notas, hora y etiquetas por registro, tope de tres fotos y conflictos de último cambio con borrado.
- `ReminderStoreTest`: 4 pruebas de recordatorios, alarma diaria, notificación con acción «Marcar hecho» y **Posponer 10 min**.
- `PhotoStoreTest`: 2 pruebas de normalización y orientación EXIF de fotos.
- `ScreenshotSmokeTest`: 9 pruebas Robolectric que levantan la app real, navegan por las cuatro pestañas, comprueban acciones, abren ajustes, el diálogo de sincronización y la sección de copia cifrada, verifican las atmósferas curadas y alternan **Reducir movimiento / Normal**, **Deshacer** en hábitos numéricos y Sí/No, capturan las lecturas y las gráficas nuevas (incluida la dispersión de registros), muestran «Notas de hoy» y eligen icono/tono dentro de las pruebas existentes.
- `SyncTlsTest`: 4 pruebas de normas del código de seguridad TLS, la huella fijada y el rechazo de direcciones `http://`.
- `AppUpdaterTest`: lee la release de GitHub (elegir el APK, versión y SHA-256) y compara versiones para decidir si hay actualización.
- `LiveSyncTest`: prueba optativa contra un anfitrión Rust real; se omite si no se define `ASTRONIUM_LIVE_CODE`. Comprueba además que se rechazan `http://` y un código de seguridad TLS incorrecto.

La ejecución normal suma **47 pruebas superadas y 1 optativa omitida**; con el anfitrión levantado se ejecutan las 48.

Para que las capturas funcionen en Robolectric se usa `GraphicsMode.NATIVE` y se dibuja directamente el `decorView`; `captureToImage()` de Compose espera un redraw de hardware que Robolectric no dispara.

Para ejecutar la prueba en vivo, con el escritorio abierto y su código visible:

```powershell
$env:ASTRONIUM_LIVE_URL = "https://127.0.0.1:39731"
$env:ASTRONIUM_LIVE_CODE = "123456"
$env:ASTRONIUM_LIVE_SECURITY_CODE = "493F 3171 33D2 43AF"
.\gradlew.bat --no-daemon testDebugUnitTest --tests app.astronium.mobile.data.LiveSyncTest
```

## Organización del código

```text
app/src/main/java/app/astronium/mobile/
├─ core/        modelos, fechas, estadísticas y reglas puras
├─ data/        SQLite, repositorio, journal, API HTTPS y datos de ejemplo
├─ ui/theme/    colores, tipografía y tema
├─ ui/components/ tarjetas, iconos, gráficas, arte Canvas y diálogos
├─ ui/screens/  Hoy, Hábitos, Progreso y Diario
├─ AppController.kt
└─ MainActivity.kt
```

La capa `core` no conoce Android; las reglas están portadas a Rust y se verifican con los mismos casos.

## Emulador

Con **WHPX activado** (`emulator-check accel` → `WHPX usable`) se arrancó `Medium_Phone_3` (Android 17 / API 37) en `emulator-5556`, se instaló el APK debug y se verificó:

- emparejamiento y sync reales con el anfitrión Rust: **634 operaciones**, pendiente 0;
- suma de un vaso en Android → pendiente 1 → sync → **635 operaciones**; el escritorio pasó de 6 a 7 vasos;
- exportación JSON real por SAF (43.125 bytes, 6 hábitos, 348 registros, 4 páginas) y validación contra el esquema;
- vista previa de importación (`6 hábitos · 348 registros · 4 páginas`);
- selección de la carpeta `Documents` por árbol SAF y copia automática real: `astronium-backup-20261230-015926.json`.

Las capturas del emulador están en [`../design/review/android-0.1/`](../design/review/android-0.1/): `05-copias-emulador.png`, `06-sync-emulador.png`, `07-hoy-emulador.png` y `backup-ejemplo-android.json`.

En la ronda 12 se repitió la verificación con el APK final y HTTPS: se instaló sobre una instalación con preferencia `http://` anterior, que quedó migrada a `https://10.0.2.2:39731` sin token ni vínculo, y se emparejó desde la interfaz con un anfitrión Rust limpio. La pantalla Dispositivos confirmó «Conexión HTTPS cifrada · certificado fijado». Un vaso sumado a «Beber agua» (6 → 7) dejó 1 operación pendiente; tras pulsar «Sincronizar ahora», el registro quedó en 635 operaciones, pendientes 0, y la base Rust mostró el valor 7. Capturas: `14-dispositivos-https-emulador.png` y `15-hoy-https-emulador.png`.

Las copias y su verificación se detallan en [`../docs/08-copias-de-seguridad.md`](../docs/08-copias-de-seguridad.md).
