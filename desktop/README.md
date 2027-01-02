# Astronium · escritorio

Corte nativo de escritorio en **Rust + egui/eframe**, con persistencia SQLite local, anfitrión de sincronización LAN para Android, fotos del diario y copias de seguridad locales. El transporte LAN usa HTTPS con certificado propio y código de seguridad TLS; las copias manuales pueden cifrarse con contraseña y las automáticas siguen siendo JSON legibles.

## Estado

Funciona como app local:

- **Hoy:** portada con arte botánico, progreso del día, racha, lista de hábitos con Sí/No y suma rápida, tarjeta «Último cambio» con **Deshacer**, **Notas de hoy** por registro con hora local y etiquetas opcionales, gráfica semanal y acceso al diario. Solo aparecen los hábitos activos programados para hoy.
- **Hábitos:** tarjetas con cumplimiento del mes en curso (día 1 a hoy), barra de avance, mejor racha y formulario para crear hábitos Sí/No, cantidad, duración o escala con seis tonos de color a elegir, **días fijos de la semana o cupo flexible de 1 a 7 días**, y **dirección al menos o como máximo** para hábitos numéricos.
- **Gestión de hábitos:** editar nombre, tipo, unidad, meta, días fijos y dirección; el formulario muestra el **historial de frecuencia y objetivo**; **pausar y reanudar** desde En pausa; archivar, restaurar, eliminar definitivamente con confirmación y **reordenar los activos** con Subir/Bajar.
- **Progreso:** periodos de 7, 30 y 90 días; constancia; comparación con el periodo anterior; días activos; mejor racha; línea de tendencia; lecturas locales derivadas de reglas; patrón semanal; distribución de hábitos numéricos por nivel de cumplimiento con chips para elegir el hábito activo; dispersión de registros y patrones por hora en seis franjas del hábito numérico elegido; mapa de calor de cinco semanas y sparklines por hábito.
- **Diario:** tira de días, página por día, edición de texto y etiquetas, búsqueda por texto/etiqueta, hasta tres fotos locales y sincronizadas por página, ilustración local, días anteriores y resumen mensual.
- **Dispositivos:** anfitrión LAN activo con dirección `https://`, dirección para el emulador, código de seis dígitos rotable, código de seguridad TLS, QR local para escanear desde Android, emparejamiento y estado de la sincronización. El QR se regenera al cambiar el código.
- **Atmósferas curadas:** Selva (original), Amanecer (terracota y crema), Río (azul petróleo) y Noche (oscura). Se eligen en Dispositivos → Apariencia, se guardan en la base local y se aplican a toda la interfaz; `ASTRONIUM_THEME=amanecer` permite arrancar con una atmósfera concreta y `ASTRONIUM_DARK=1` sigue funcionando como atajo a Noche.
- **Movimiento:** Dispositivos → Apariencia → Movimiento permite elegir «Normal» o «Reducir movimiento». El ajuste se guarda en la base local y desactiva las animaciones de egui (`animation_time = 0`); `ASTRONIUM_REDUCE_MOTION=1` permite arrancar con él activo. No cambia las animaciones del sistema operativo.
- **Recordatorios:** varios avisos diarios por hábito, panel bajo cada tarjeta, aviso flotante dentro de la app con «Marcar hecho»/«Abrir y sumar» y **Posponer 10 min**, y limpieza al borrar hábitos o restablecer la demo. En hábitos con cupo semanal, el recordatorio se omite cuando ya se cumplieron los días de la semana.
- **Respaldos:** copia JSON automática a una carpeta elegida (6 h, día o semana; retención de 5, 10 o 20) con las fotos del diario incrustadas, copia manual, **exportación cifrada opcional con contraseña (AES-256-GCM)**, exportación CSV por tablas, importación JSON con vista previa y confirmación.
- **Actualizaciones y apoyo:** en Dispositivos → Ajustes, «Buscar actualizaciones» consulta la última release pública de GitHub con `self_update` y «Instalar actualización» descarga el ejecutable oficial por HTTPS con TLS nativo de Windows (Schannel), comprueba su SHA-256 y reemplaza el binario. Aparecen el enlace a Ko-fi (`ko-fi.com/eddydktslorp`), el QR de Yape, «Descargar QR» (lo guarda en Descargas), «Por eddydktslorp» y la señal «Diseño Studio · StudioTheme · studio-ui». La sección **Inicio automático** permite registrar o quitar Astronium del inicio de sesión de Windows; está desactivada por defecto.

La base de datos se guarda en `%APPDATA%\Astronium\astronium.db` cuando esa carpeta es escribible. Si no lo es, Astronium pasa a `Documentos\Astronium Datos` (o a `AstroniumDatos` junto al ejecutable) y muestra un banner con la ubicación elegida; también se puede forzar una carpeta con `ASTRONIUM_DATA_DIR`. Si una base existente no se puede abrir, la sesión queda en memoria con un aviso visible para evitar crear datos nuevos en otra ruta. La app arranca vacía en release y debug; los datos de ejemplo solo se crean si se define `ASTRONIUM_DEMO=1`.

- **Rendimiento y release:** el anfitrión LAN despierta la interfaz solo al cambiar la generación de datos; los temporizadores de recordatorios y copias fijan el siguiente repintado. El perfil release usa `lto = "thin"`, `codegen-units = 1` y `strip = true`. El release de Windows no abre consola y el icono se incrusta en ventana y ejecutable.

El anfitrión escucha en `0.0.0.0:39731`. Android se conecta por HTTPS con `POST /api/pair` y `POST /api/sync` usando el código de 6 dígitos, el código de seguridad TLS y el token que muestra Dispositivos. El certificado autofirmado se guarda junto a la base como `lan-cert.pem` y `lan-key.pem`; Android fija su huella al vincular. El servidor decide las ediciones por última versión y conserva la marca tras un borrado; el `GET` acepta `If-None-Match`. Detalles y límites en [`../docs/07-sincronizacion-local.md`](../docs/07-sincronizacion-local.md), [`../docs/17-sincronizacion-https.md`](../docs/17-sincronizacion-https.md) y [`../docs/47-sincronizacion-lww-y-etag.md`](../docs/47-sincronizacion-lww-y-etag.md).

El ejecutable release de la versión 1.0.0 está en [`../artifacts/astronium-desktop-1.0.0-windows-x64.exe`](../artifacts/astronium-desktop-1.0.0-windows-x64.exe) y en [GitHub Releases](https://github.com/eddydktslorp/Astronium/releases/tag/v1.0.0). Para sembrar los datos de ejemplo se puede definir `ASTRONIUM_DEMO=1` antes de iniciar.

## Compilar y ejecutar

Requisitos:

- Rust estable con el target de Windows.
- En esta máquina se usó el toolchain **GNU** porque el compilador MSVC falló al compilar el SQLite embebido:

```powershell
$env:PATH = "$env:USERPROFILE\.cargo\bin;$env:PATH"
cargo +stable-x86_64-pc-windows-gnu test --workspace
cargo +stable-x86_64-pc-windows-gnu run -p astronium-desktop
```

El workspace incluye `.cargo/config.toml` para que los archivos temporales del compilador C queden en `target/`. Si se usa el toolchain MSVC y `cl.exe` funciona normalmente, los mismos comandos funcionan sin el `+stable-...`.

## Pruebas

```powershell
cargo +stable-x86_64-pc-windows-gnu test --workspace
```

- `astronium-core`: 12 pruebas de reglas de cumplimiento (al menos y como máximo), rachas con días fijos, constancia, lecturas locales, patrón semanal, histograma y mapa de calor.
- `astronium-protocol`: 6 pruebas de tipos wire, copia portable y cifrado de copias.
- `astronium-store`: 12 pruebas de SQLite, journal, idempotencia, `log.add`, reconstrucción, restablecimiento, copia JSON, hábitos, pausa, días fijos, cupo semanal, dirección del objetivo, orden de hábitos, fotos del diario, `set_log_value` para deshacer, tope de tres fotos, nota, hora y etiquetas por registro, y conflictos de último cambio con borrado.
- `astronium-desktop`: 15 pruebas del servidor de sincronización y su certificado TLS reutilizable, copias/CSV con fotos, copia cifrada, normalización de fotos, cambio de atmósfera y de movimiento reducido en tiempo de ejecución, recordatorios (incluida la posposición), notificación nativa y guardado del QR de apoyo. Total del workspace: 45.

## Capturas generadas desde la app real

Las capturas se obtuvieron con el modo interno de eframe (`__screenshot`) sin usar automatización de escritorio. El binario lee `ASTRONIUM_START_SCREEN` para abrir una pantalla concreta y `EFRAME_SCREENSHOT_TO` para guardar el primer cuadro y salir:

```powershell
$env:APPDATA = "$PWD\target\desktop-userdata"   # datos de ejemplo aislados
$env:ASTRONIUM_START_SCREEN = "progress"        # today | habits | progress | diary | devices
$env:ASTRONIUM_DARK = "1"                       # opcional: captura en tema oscuro
$env:ASTRONIUM_THEME = "amanecer"               # opcional: selva | amanecer | rio | noche
$env:ASTRONIUM_OPEN_REMINDERS = "1"             # opcional: abre el panel del primer hábito
$env:ASTRONIUM_PROGRESS_SCROLL = "1150"         # opcional: desplaza Progreso para capturas internas
$env:ASTRONIUM_FORCE_REMINDER_CHECK = "1"       # opcional: comprueba recordatorios en el primer cuadro
$env:ASTRONIUM_OPEN_ADD_HABIT = "1"              # opcional: abre el formulario de nuevo hábito
$env:EFRAME_SCREENSHOT_TO = "$PWD\target\screenshots\progress.png"
.\target\debug\astronium-desktop.exe
```

Las capturas publicadas están en [`../design/review/desktop-0.1/`](../design/review/desktop-0.1/).

## Estructura

```text
desktop/
├─ crates/
│  ├─ astronium-core/     modelos, fechas, estadísticas puras
│  ├─ astronium-store/    SQLite, migración UUID, journal, operaciones y copia
│  ├─ astronium-protocol/ tipos JSON de operaciones y sincronización
│  └─ astronium-desktop/  app eframe, UI, arte y anfitrión LAN
├─ .cargo/config.toml
└─ Cargo.toml
```

El núcleo Rust no conoce egui ni SQLite. Las reglas están alineadas con `core/Stats.kt` de Android y se verifican con los mismos casos de ejemplo.

## Límites conocidos

- La dirección y el código de seguridad TLS se escriben a mano.
- Cada sincronización de Android reproduce el registro completo.
- La exportación manual de copias se puede cifrar con contraseña; las copias automáticas se guardan en claro.
