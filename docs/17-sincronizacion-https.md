# HTTPS en la sincronización local

**Estado:** disponible en escritorio y Android. Sustituye al HTTP en claro de la primera versión.

## Qué protege

El anfitrión Rust abre un servidor HTTPS en `0.0.0.0:39731`. El cliente Android sólo acepta `https://` y fija el certificado del anfitrión con su huella SHA-256. Así se cifran el token de sincronización, el registro de operaciones, las fotos del diario y las respuestas del anfitrión durante el tránsito por la red local.

El certificado es autofirmado. El anfitrión lo genera una vez con `rcgen`, lo guarda como `lan-cert.pem` y `lan-key.pem` en la misma carpeta que `astronium.db`, y lo reutiliza en los siguientes arranques. Incluye los nombres `localhost`, `127.0.0.1`, `10.0.2.2` y las IPv4 locales detectadas. Android no depende de la cadena de una CA ni del nombre: comprueba la huella exacta del certificado hoja presentado y su vigencia.

## Cómo se comprueba sin servidor de confianza

1. El escritorio muestra en **Dispositivos** el **código de seguridad TLS**: los primeros 16 caracteres hexadecimales de la huella SHA-256, en mayúsculas y cuatro grupos de cuatro (por ejemplo `493F 3171 33D2 43AF`).
2. Android, antes de enviar nada, hace `GET /api/ping` con un contexto TLS permisivo sólo para leer el certificado hoja del servidor y calcula su SHA-256. Lo compara con el código que la persona copió del portátil.
3. Si coincide, el `POST /api/pair` ya usa el `PinnedTrustManager` de Android, que exige el SHA-256 completo del certificado y su vigencia. Se guarda la huella completa (64 hex) junto al token; las siguientes peticiones de `/api/sync` y `/api/photo/…` usan el mismo pin.
4. Un código TLS incorrecto, un certificado distinto o una dirección `http://` se rechazan antes de emparejar. Si una versión anterior tenía guardada una dirección `http://`, se migra a `https://` y se borran el token y el vínculo para obligar a volver a emparejar.

El `HostnameVerifier` de Android también valida el pin. No se envía el token en la primera lectura del certificado. Al restaurar una copia o cambiar de red no cambia el certificado mientras se conserve la carpeta de datos; si se borra la identidad del anfitrión, hay que volver a emparejar.

## Dónde está

- **Rust:** `desktop/crates/astronium-desktop/src/sync_server.rs` genera/carga la identidad, calcula la huella y el código, y arranca `tiny_http` con `ssl-rustls`. La pantalla Dispositivos muestra dirección HTTPS y código TLS.
- **Android:** `data/SyncApi.kt` concentra `normalizeBase`, `normalizeSecurityCode`, `probeFingerprint` y el cliente HTTPS con el `X509TrustManager` fijado. `AppController.kt` orquesta la comprobación previa y guarda el pin; `ui/components/AstroDialogs.kt` añade el campo **Código de seguridad TLS** y muestra el estado «Conexión HTTPS cifrada · certificado fijado».
- **Dependencias:** el servidor añade `rcgen` y la función `ssl-rustls` de `tiny_http`; Android usa las clases TLS estándar del JDK/Android, sin dependencias nuevas.

## Verificación

- **Rust:** 33 pruebas superadas en el workspace. `tls_identity_is_reused_and_its_security_code_is_stable` comprueba que la identidad se reutiliza, que la huella es SHA-256 hexadecimal y que el código son sus cuatro primeros grupos.
- **Android:** 35 pruebas superadas y 1 optativa omitida en la ejecución normal. `SyncTlsTest` cubre el código de seguridad, la normalización, el rechazo de `http://` y la validación de la huella. `ScreenshotSmokeTest` abre el diálogo Dispositivos y desplaza hasta el campo de código TLS.
- **Prueba en vivo:** `LiveSyncTest` se ejecutó contra el anfitrión Rust real en `https://127.0.0.1:39731` con 36 pruebas y ninguna omitida. Rechazó un intento `http://`, rechazó un código de seguridad TLS incorrecto sin quedar vinculado y, con los datos correctos, emparejó, reconstruyó el registro desde el anfitrión y envió «Regalo del móvil». El escritorio recibió el hábito y las operaciones nuevas.
- **Captura del anfitrión:** el ejecutable de escritorio arrancó con el servidor TLS en una base aislada y mostró la dirección `https://` y el código de seguridad TLS en Dispositivos.
- **Emulador Android 17 / API 37 (WHPX, `Medium_Phone_3`):** se instaló el APK final sobre una instalación con la dirección `http://10.0.2.2:39731` y token antiguos; al abrir, Android guardó `https://10.0.2.2:39731` y eliminó token y vínculo. Luego, desde la interfaz y contra un anfitrión limpio, se escribieron la dirección, el código de emparejamiento y el código TLS; el diálogo mostró «Conexión HTTPS cifrada · certificado fijado». Al pulsar **Sincronizar ahora**, Android recibió 634 operaciones. Después se sumó un vaso a «Beber agua» (6 → 7), el diálogo mostró 1 operación pendiente y, tras sincronizar, 635 operaciones y 0 pendientes; la base Rust quedó con el registro de agua en 7. Capturas: [`14-dispositivos-https-emulador.png`](../design/review/android-0.1/14-dispositivos-https-emulador.png) y [`15-hoy-https-emulador.png`](../design/review/android-0.1/15-hoy-https-emulador.png).

## Límites

- El código de seguridad TLS se escribe y compara a mano.
- No hay interfaz para rotar el certificado ni revocar un token por dispositivo. El código de emparejamiento de 6 dígitos se puede rotar en Dispositivos.
- El certificado autofirmado no depende de una CA; la confianza proviene del pin guardado. Una primera conexión sin comparar el código sería vulnerable a un intermediario, por eso el campo es obligatorio.
- El puerto sigue siendo fijo (`39731`) y el cursor de sincronización sigue siendo completo desde `seq = 0`.
