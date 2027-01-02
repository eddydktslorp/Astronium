# Sincronización local entre Rust y Android

**Estado:** implementación funcional. Desde la ronda 11 el transporte LAN es HTTPS con certificado propio y huella fijada por Android; el detalle de esa capa está en [`17-sincronizacion-https.md`](17-sincronizacion-https.md).

## Qué se añadió

### Identidad y registro de operaciones

- Los hábitos tienen ahora un `uuid` estable además de su clave local.
- Las bases SQLite migran desde la versión 1: añaden la columna y rellenan los UUID existentes.
- Cada edición local (alta de hábito, marcar/desmarcar, sumar, escribir/borrar diario) genera una operación en `outbox`. Se registra también en `applied_ops` para no repetirla por accidente.
- Un sello lógico monótono (`hlc_wall_ms`, `hlc_counter`) y un `device_id` persistente acompañan a cada operación.
- El anfitrión mantiene `sync_ops` con `seq` creciente.
- Los datos de ejemplo usan UUID deterministas iguales en Android y Rust para que la primera fusión no duplique hábitos.

### Anfitrión Rust

La app abre automáticamente un anfitrión HTTPS en `0.0.0.0:39731` (la app sigue siendo utilizable aunque el puerto esté ocupado; en ese caso lo explica en Dispositivos).

- `GET /api/ping`.
- `POST /api/pair` con código de 6 dígitos; devuelve un token persistente.
- `POST /api/sync` protegido por `X-Astronium-Token`.
- Las operaciones entrantes se validan, ordenan, aplican exactamente una vez y responden con el registro.
- La pantalla Dispositivos muestra la dirección local, la dirección del emulador (`10.0.2.2`), el código y permite rotarlo.
- La pantalla Dispositivos muestra también el código de seguridad TLS derivado del certificado. El certificado autofirmado se guarda como `lan-cert.pem`/`lan-key.pem` junto a la base y se reutiliza en los siguientes arranques.
- El bucle de la interfaz se despierta cada 800 ms para comprobar si el anfitrión aplicó cambios y recargar la vista.

El anfitrión guarda también sus propias ediciones en la cola y las publica antes de atender una sincronización. Así, un hábito creado en el escritorio aparece en el siguiente sync de Android.

### Cliente Android

- La pantalla **Dispositivos** (icono de sincronización de Hoy) permite escribir la dirección y el código, vincular y sincronizar.
- `SyncApi` hace las llamadas HTTPS con certificado fijado en un hilo de fondo.
- `AppController` actualiza el estado de Compose en el hilo principal: conectando, al día, errores y operaciones pendientes.
- Tras recibir la respuesta, Android reconstruye sus datos desde el registro ordenado del anfitrión y vacía la outbox.

### Por qué se reconstruye en vez de sólo añadir cambios recibidos

El caso difícil es una edición propia sin sincronizar y otra edición del portátil sobre el mismo hábito. Si el cliente sólo aplicase las operaciones del anfitrión y se saltase las propias ya aplicadas, el orden relativo podría dejar estados distintos. Reproducir el registro completo desde cero, después de que el anfitrión haya aceptado la outbox, produce el mismo estado en ambos clientes. El coste actual (unos cientos de operaciones) es pequeño para uso personal; más adelante se puede optimizar con instantáneas y cursores.

## Cómo probarlo a mano

1. Arranca el escritorio en debug:

   ```powershell
   cd <carpeta-del-proyecto>\desktop
   $env:PATH = "$env:USERPROFILE\.cargo\bin;$env:PATH"
   cargo +stable-x86_64-pc-windows-gnu run -p astronium-desktop
   ```

2. Abre **Dispositivos** en el escritorio y anota la dirección, el código de 6 dígitos y el código de seguridad TLS.
3. En Android, toca el icono de sincronización de Hoy, escribe la dirección `https://`, el código y el código de seguridad TLS, y pulsa **Vincular y sincronizar**.
4. En Android crea o marca un hábito y vuelve a sincronizar; en el escritorio debe aparecer al recargarse la vista. El camino inverso también funciona.

En el emulador de Android la dirección es `https://10.0.2.2:39731`. En un teléfono hay que usar la IP de la red local que muestra el portátil. Si había una dirección `http://` guardada, Android la migra y pide volver a vincular para comprobar el certificado.

## Verificación realizada

- **Rust:** 33 pruebas superadas en el workspace; incluye la prueba de reutilización de la identidad TLS.
- **Android:** 35 pruebas superadas y 1 optativa omitida en la ejecución normal; con el anfitrión levantado pasan las 36.
- **Prueba en vivo con HTTPS (ronda 11):** se arrancó el escritorio con una base de ejemplo y `LiveSyncTest` se ejecutó contra `https://127.0.0.1:39731`. Android rechazó antes `http://` y un código de seguridad TLS incorrecto; con los datos correctos emparejó, recibió el registro y envió «Regalo del móvil», que apareció en la base del escritorio. La sincronización siguiente también pasó.
- **Prueba en vivo anterior (con HTTP, antes de TLS):** la base pasó de 6 a 7 hábitos y contenía «Regalo del móvil»; «Creado en el portátil» se recibió en una segunda ejecución. La pantalla de Dispositivos mostraba la dirección y el código de emparejamiento.

### Sobre el emulador

Tras instalar el controlador y reiniciar, `emulator-check accel` informó **WHPX usable**. Se arrancó un AVD dedicado (`Medium_Phone_3`, Android 17 / API 37, `emulator-5556`) y se instaló el APK debug real.

- Primer sync desde el diálogo Dispositivos: **Al día · 634 operaciones**, `Operaciones locales pendientes: 0`.
- Se sumó un vaso en Android; el pendiente pasó a 1 y, tras **Sincronizar ahora**, el resultado fue **Al día · 635 operaciones**.
- La base del escritorio pasó de `seq 634` a `seq 635` y el valor de «Beber agua» pasó de 6.0 a 7.0; la última operación fue `log.add`.
- Capturas reales del emulador: [`06-sync-emulador.png`](../design/review/android-0.1/06-sync-emulador.png) y [`07-hoy-emulador.png`](../design/review/android-0.1/07-hoy-emulador.png).

La prueba con Robolectric y el anfitrión real sigue existiendo como `LiveSyncTest` para ejecuciones sin emulador.

## Límites conocidos

- HTTPS con certificado autofirmado: Android fija el SHA-256 al vincular y compara el código de seguridad TLS. El código de 64 bits se introduce a mano; si el certificado cambia hay que volver a emparejar.
- El registro se puede pedir con `cursor`; desde la actualización del 1 de enero de 2027 el `GET` admite `If-None-Match` y responde `304` si no hay cambios. El `POST` también devuelve `ETag`.

## Conflicto entre ediciones

Desde el 1 de enero de 2027, una versión por entidad decide qué operación se aplica: gana la tupla `(wall_ms, counter, device_id, op_id)` mayor. La marca sobrevive al borrado para que una operación vieja no recree la entidad. Android guarda un cursor y un `ETag` para no reconstruir la base en cada comprobación sin cambios. El detalle y las pruebas están en [`47-sincronizacion-lww-y-etag.md`](47-sincronizacion-lww-y-etag.md).
- El código de emparejamiento se rota manualmente; no hay lista de dispositivos ni revocación por dispositivo.
- El puerto es fijo (`39731`).
- Android sólo acepta el certificado hoja fijado; no verifica la cadena de una CA. La primera lectura del certificado en `/api/ping` usa TLS permisivo para poder comparar el código antes de enviar token o datos.
- Un reinicio del anfitrión conserva el token y el registro; «Restablecer demostración» en debug borra el registro y reinicia la identidad de emparejamiento.
