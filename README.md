# Astronium

Registra hábitos y un diario en Windows y Android. Cada app guarda en SQLite local y las dos pueden sincronizarse por la red doméstica con HTTPS. No hay cuentas ni servidor en internet.

## Descargar

La última versión publicada es [Astronium 1.0.0](https://github.com/eddydktslorp/Astronium/releases/tag/v1.0.0).

- **Windows x64:** `astronium-desktop-1.0.0-windows-x64.exe`, portable; no necesita instalador.
- **Android:** `astronium-1.0.0-android-debug.apk`, firmado con clave de depuración. Para instalarlo hay que permitir apps de origen desconocido.
- **Integridad:** [`artifacts/SHA256SUMS.txt`](artifacts/SHA256SUMS.txt). Los mismos archivos están en [`artifacts/`](artifacts/).

## Inicio rápido

1. Abre el ejecutable en Windows o instala el APK en Android. Ambas apps empiezan con la base vacía. Para capturas y pruebas aisladas, el escritorio puede crear datos de ejemplo con `ASTRONIUM_DEMO=1`.
2. En Windows, entra en **Dispositivos** para ver la dirección HTTPS, el QR de emparejamiento y el código de seguridad TLS. En Android, abre **Dispositivos** y escanea el QR o escribe esos datos.
3. Comprueba que el código TLS coincida en ambas pantallas. Después de vincular, los cambios se envían al escritorio por la red local. Los dos equipos deben estar en la misma red y el anfitrión de escritorio tiene que estar abierto.

Para saber si hay una versión nueva, usa **Ajustes → Buscar actualizaciones** en cualquiera de los dos clientes. El actualizador consulta las releases públicas de GitHub y solo descarga cuando la versión es mayor.

## Requisitos reales

- **Para usar:** Windows 10/11 x64 o Android 8.0 o superior (API 26).
- **Para sincronizar:** ambos dispositivos en la misma red local y la app de escritorio abierta. No hay servidor en internet.
- **Para compilar:** Rust 1.101 en Windows, JDK 21 y SDK de Android 36. Las guías completas están en [desktop/README.md](desktop/README.md) y [android/README.md](android/README.md).

## Compilar desde el código

Escritorio. Se probó con Rust 1.101 en Windows:

```powershell
cd desktop
cargo build --release -p astronium-desktop
```

El ejecutable queda en `desktop/target/release/astronium-desktop.exe`.

Android. Se probó con JDK 21 y el SDK de Android 36:

```powershell
cd android
.\gradlew.bat assembleDebug
```

El APK queda en `android/app/build/outputs/apk/debug/app-debug.apk`. En Linux o macOS el wrapper es `./gradlew`.

Para ejecutar las pruebas:

```powershell
cd desktop
cargo test --workspace

cd ..\android
.\gradlew.bat testDebugUnitTest
```

No hay CI configurado en el repositorio; estas comprobaciones se ejecutan a mano.

## Capturas de uso

Son capturas de la app en ejecución; no son maquetas.

| Escritorio | Android |
| --- | --- |
| ![Nuevo hábito con cupo semanal](screenshots/01-escritorio-cupo-semanal.png) | ![Nuevo hábito con icono y color](screenshots/04-android-nuevo-habito.png) |
| ![Progreso por franjas horarias](screenshots/02-escritorio-progreso.png) | ![Patrón semanal en Progreso](screenshots/05-android-progreso.png) |
| ![Emparejamiento por QR](screenshots/03-escritorio-emparejamiento-qr.png) | ![Sincronización con QR](screenshots/06-android-sincronizacion-qr.png) |

[Ajustes de escritorio con actualizador, Ko-fi, QR de Yape y autoría](screenshots/07-escritorio-apoyo-y-actualizador.png).

## Uso

- **Hábitos:** Sí/No o numéricos con meta mínima o máxima, paso, unidad, color e icono. La tarjeta muestra el cumplimiento del mes en curso. Se puede elegir días fijos o un cupo de 1 a 7 días por semana; también se pueden pausar o archivar sin borrar el historial.
- **Registro diario:** desde Hoy se marca o se suma un avance. Cada registro admite una nota de hasta 280 caracteres, una hora `HH:MM` y hasta cinco etiquetas. Al cambiar solo la cantidad se conservan los metadatos.
- **Diario:** una página por día con texto, etiquetas, búsqueda y hasta tres fotos. Las fotos se guardan por hash y se incluyen en las copias JSON.
- **Progreso:** rachas, porcentaje de cumplimiento, mapa de constancia, patrón semanal, distribución por nivel, dispersión de valores, patrones por hora y hasta tres lecturas calculadas con reglas locales.
- **Recordatorios:** diarios por hábito, con notificación del sistema, acción para marcar o sumar y opción de posponer diez minutos. Si un cupo semanal ya está cumplido, no se avisa.
- **Copias:** exportación e importación JSON con vista previa, CSV, copias automáticas con retención y exportación manual cifrada con contraseña (AES-256-GCM en el sobre).
- **Sincronización:** altas, cambios, archivos y fotos viajan como operaciones con `UUID`; el cliente puede trabajar sin conexión y reconstruir el estado desde el registro. El certificado del anfitrión es propio y Android fija su huella. Si dos equipos cambian la misma entidad, se aplica la operación más reciente; una marca por entidad impide que una copia vieja recree algo borrado. Android reutiliza un `ETag` para no descargar ni reconstruir cuando no hay cambios.

## Cuándo no usarlo

- Solo hay clientes para Android y Windows x64. No hay versión web, iOS ni macOS.
- La sincronización no cruza internet: el anfitrión Rust escucha en la red local y solo mientras la app está abierta. No hay relé, nube ni servidor público.
- Es una app de una sola persona. No hay cuentas, avisos sociales, chats, retos ni dispositivos compartidos entre varias personas.
- No da consejos médicos ni diagnósticos. Tampoco es un medidor clínico de ánimo o sueño.
- No incluye widgets ni importación de Loop. La base SQLite local no está cifrada; las copias JSON sí se pueden cifrar al exportarlas.
- El APK es un build de prueba: no está en Play Store y las versiones futuras deben firmarse con la misma clave de depuración para que Android las acepte encima.
- El actualizador no es silencioso: en Windows pide reiniciar y en Android abre el instalador del sistema.
- No hay gestión de dinero dentro de la app. Ko-fi es un enlace externo y Yape un código QR; solo aparecen en Ajustes. El QR se puede guardar con **Descargar QR**.

## Dónde se guardan los datos

En Windows la base se abre primero en `%APPDATA%\Astronium\astronium.db`. Si esa carpeta no se puede escribir, la app busca una base existente en `%LOCALAPPDATA%`, `Documentos\Astronium Datos`, `AstroniumDatos` junto al ejecutable o `.\AstroniumDatos`; si no hay ninguna, crea la primera ubicación disponible y lo muestra con un banner.

Para forzar una carpeta concreta se puede definir `ASTRONIUM_DATA_DIR`. En Android los datos viven en la base privada de la app y la copia automática del sistema está desactivada.

## Verificación

- **Rust:** `cargo test --workspace` → 45 pruebas, 0 fallos.
- **Android:** `.\gradlew.bat testDebugUnitTest` → 48 pruebas, 0 fallos y 1 omitida (`LiveSyncTest`, que necesita el anfitrión encendido).
- **Builds:** `cargo build --release -p astronium-desktop` y `assembleDebug` terminaron correctamente. El ejecutable sale con código 0 y sin texto en stdout ni stderr.
- **Revisión de calidad:** el cotejo de los 22 puntos vigentes está en [`docs/48-revision-22-criterios.md`](docs/48-revision-22-criterios.md). Las revisiones anteriores están en [`docs/44-revision-calidad-13-puntos.md`](docs/44-revision-calidad-13-puntos.md) y [`docs/43-calidad-dakota-helper-1.0.0.md`](docs/43-calidad-dakota-helper-1.0.0.md). Siguen vigentes límites como la firma de depuración del APK.
- **Historial:** los commits recientes se describen en [`docs/45-convenciones-de-commits.md`](docs/45-convenciones-de-commits.md).
- **Ajustes de la entrega 1.0.0:** semana de lunes a domingo, letras de día en español y arranque sin datos de ejemplo en [`docs/46-ajustes-de-arranque-y-calendario.md`](docs/46-ajustes-de-arranque-y-calendario.md).
- **Sincronización y QR descargable:** conflictos de último cambio, marcas de borrado, `ETag` y **Descargar QR** en [`docs/47-sincronizacion-lww-y-etag.md`](docs/47-sincronizacion-lww-y-etag.md).
- **Criterios ampliados:** revisión de los 22 puntos vigentes en [`docs/48-revision-22-criterios.md`](docs/48-revision-22-criterios.md).

## Documentación

- [`docs/04-arquitectura-y-flujos.md`](docs/04-arquitectura-y-flujos.md): alcance, pantallas, modelo de datos y sincronización.
- [`docs/41-emparejamiento-qr.md`](docs/41-emparejamiento-qr.md): QR local, escaneo, validación y TLS.
- [`docs/47-sincronizacion-lww-y-etag.md`](docs/47-sincronizacion-lww-y-etag.md): conflictos entre clientes y comprobaciones condicionales.
- [`android/README.md`](android/README.md) y [`desktop/README.md`](desktop/README.md): compilación, variables de entorno y pruebas de cada cliente.
- [`design/studio/studio.css`](design/studio/studio.css): tokens del sistema visual Studio usados por la interfaz.

<details>
<summary>Notas de las versiones anteriores y detalles por función</summary>

El directorio [`docs/`](docs/) reúne 45 notas de trabajo: sincronización HTTPS y QR, copias y cifrado, recordatorios, hábitos, horas y etiquetas, accesibilidad de las gráficas, temas, ajustes de movimiento reducido, importación CSV y decisiones de la entrega. No hace falta leerlas para usar la app; están para quien tenga que cambiar algo después.

</details>

## Licencia y autoría

Astronium es un proyecto de [eddydktslorp](https://github.com/eddydktslorp). Se distribuye bajo la **Licencia No Comercial de Astronium 1.0** (`LicenseRef-Astronium-NonCommercial-1.0`): se puede usar y compartir para fines personales, educativos, de investigación o benéficos sin ánimo de lucro, con atribución; no se permite la venta ni el uso comercial sin permiso. El texto completo está en [`LICENSE`](LICENSE).

## Apoyo

Este proyecto es libre y no comercial. Si te sirve, puedes apoyar su desarrollo en [Ko-fi](https://ko-fi.com/eddydktslorp) o con [Yape (QR)](desktop/crates/astronium-desktop/assets/yape-qr.png).

![Código QR de Yape para apoyar a Astronium](desktop/crates/astronium-desktop/assets/yape-qr.png)
