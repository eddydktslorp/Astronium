# Emparejamiento por QR

Android puede leer los datos de conexión desde un QR que muestra el escritorio. La entrada manual sigue disponible y ambos caminos usan la misma verificación TLS antes de vincular.

Con este flujo se cierra el último pendiente conocido del alcance 1.0 descrito en `docs/37-cierre-ronda-40.md`.

## Escritorio

- **Dispositivos → anfitrión LAN activo** muestra, debajo del código de emparejamiento y del código de seguridad TLS, un QR con:
  - la dirección HTTPS de la red local que anuncia el anfitrión;
  - el código de emparejamiento de seis dígitos;
  - el código corto de seguridad TLS.
- El QR se genera localmente con la biblioteca Rust `qrcode` y se dibuja como una textura de egui. No se envía nada a Internet.
- Al pulsar **Nuevo código**, el QR se vuelve a dibujar con el código nuevo. El texto de ayuda indica que se escanee desde Android → Dispositivos.
- El código QR es compacto: JSON con `type: "astronium-pair"`, `version: 1`, `url`, `code` y `security`. No contiene el token de sincronización ni datos de hábitos.
- Para el emulador Android puede seguir usándose la dirección manual `https://10.0.2.2:39731`; el QR contiene la dirección LAN que ve el portátil.

## Android

- **Dispositivos → Escanear QR del portátil** abre la captura de cámara de ZXing (`zxing-android-embedded`). El APK declara el permiso `CAMERA`; el diálogo del sistema se encarga de pedirlo.
- Si el QR es válido, se rellenan la dirección, el código de seis dígitos y el código de seguridad TLS en el mismo formulario. El usuario sigue pulsando **Vincular y sincronizar**.
- Antes de vincular, la app comprueba el certificado presentado por el portátil y compara el código de seguridad con el del QR, igual que en el flujo manual. La huella queda fijada solo si coinciden.
- Un QR ajeno, una versión desconocida, un código de emparejamiento que no tenga seis dígitos o un código TLS inválido muestran un aviso y no rellenan los campos.

## Implementación

- `desktop/crates/astronium-desktop/src/sync_server.rs`: `pairing_payload_for` construye el JSON y `pairing_payload` lo alimenta con `address`, `pair_code` y `security_code` del anfitrión.
- `desktop/crates/astronium-desktop/src/main.rs`: `pairing_qr_image` convierte los módulos de `qrcode` en una `ColorImage`; `AstroniumApp::ensure_pairing_qr` crea o reemplaza la textura solo cuando cambia el payload. `draw_devices` muestra el QR y el texto de ayuda.
- `android/.../data/SyncApi.kt`: `PairingQr` y `parsePairingQr` validan y normalizan el contenido.
- `android/.../ui/components/AstroDialogs.kt`: `SyncDialog` usa `ScanContract` y `ScanOptions`, rellena los tres campos y mantiene el flujo manual y los errores locales.
- Dependencia Android añadida: `com.journeyapps:zxing-android-embedded:4.3.0` (ZXing core 3.4.1). Dependencia Rust ya añadida: `qrcode = { version = "0.14", default-features = false }`.

## Verificación

- Rust: `cargo +stable-x86_64-pc-windows-gnu test -p astronium-desktop tls_identity_is_reused_and_its_security_code_is_stable`: la prueba existente valida el JSON del QR, su versión, URL, código y seguridad.
- Android: `./gradlew.bat --no-daemon testDebugUnitTest --tests 'app.astronium.mobile.ui.ScreenshotSmokeTest.syncDialogCanOpen'`: amplía la prueba existente con el parser del QR (válido e inválido) y comprueba que el botón «Escanear QR del portátil» aparece en el diálogo.
- Captura de escritorio: `design/review/desktop-0.1/34-emparejamiento-qr.png`, generada con `ASTRONIUM_START_SCREEN=devices` y `ASTRONIUM_DEVICES_SCROLL=330` sobre una base aislada. El QR de la captura se decodificó con ZXing 3.4.1 y devolvió la misma URL, el mismo código de seis dígitos y el mismo código TLS visibles en la pantalla.
- Emulador Android 17 / API 37: el APK compilado se instaló, el diálogo mostró «Escanear QR del portátil» y, tras conceder el permiso de cámara, pulsar el botón abrió `com.journeyapps.barcodescanner.CaptureActivity` con la vista de cámara activa. Capturas: `design/review/android-0.1/28-sincronizacion-qr-dialogo.png` y `design/review/android-0.1/29-escaner-qr-emulador.png`.

No se añadieron pruebas nuevas: se ampliaron la prueba TLS de escritorio y la prueba de diálogo de Android. La vista de cámara se comprobó en el emulador; no se probó con una cámara física ni se apuntó a un QR impreso.

## Límites

- Escanear el QR no sustituye la verificación del certificado: el código TLS se comprueba contra el certificado antes de enviar el código de emparejamiento.
- El QR contiene un código rotable de emparejamiento y la dirección LAN del portátil; debe compartirse solo con el teléfono propio. No contiene el token de sincronización ni el historial.
- La cámara es opcional para usar Astronium: la ruta manual sigue existiendo y no requiere permisos de cámara.
