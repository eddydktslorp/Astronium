# Sincronización: gana el último cambio y se evita descargar de más

**Estado:** implementado el 1 de enero de 2027 sobre la release 1.0.0 existente.

## El problema

El registro de operaciones resolvía bien los aumentos repetidos, pero no tenía una regla de conflicto para una edición vieja que llegaba después de una más reciente. Tampoco recordaba una entidad borrada, así que una operación antigua podía recrearla. Además, cada `POST /api/sync` devolvía el registro completo aunque el cliente ya estuviera al día, y Android lo reconstruía todo después de cada envío.

## Regla de conflicto

- Cada operación sigue llevando su reloj lógico (`wall_ms`, `counter`), su `device_id` y su `op_id`. El formato del protocolo no cambió.
- Escritorio y Android guardan la versión aceptada por entidad en `entity_versions`. Las claves son `habit:{id}`, `log:{habit_id}:{date}` y `diary:{date}`; las operaciones de otras clases no entran en esta comparación.
- Una versión nueva sustituye a la anterior solo si la tupla `(wall_ms, counter, device_id, op_id)` es mayor. Si no, la operación se registra como vista pero no vuelve a aplicarse. La fila de versión no se borra al borrar la entidad: por eso una copia vieja no puede resucitar algo eliminado (el «tombstone» es esa marca de versión).
- Las ediciones locales también apuntan su versión, y al aceptar una operación remota el reloj local avanza. El siguiente cambio propio queda por encima de lo que ya vio.
- Android guarda la misma regla en `SyncJournal`; la base local sube a la versión 10 para crear `entity_versions`. `resetDemo` e importar una copia limpian esas marcas y reconstruyen el estado desde el registro.

La prueba nueva es `lww_rejects_stale_remote_and_delete_leaves_tombstone` en Rust y `lwwRejectsStaleRemoteAndDeleteLeavesTombstone` en Android. Cubren una edición remota más nueva, una más vieja que no debe pisarla y una operación antigua posterior a un borrado.

## No repetir trabajo

- El anfitrión añade un `ETag` a cada respuesta de `POST /api/sync`. En `GET /api/sync?cursor=…` acepta `If-None-Match` y contesta `304 Not Modified` sin cuerpo si el registro no cambió.
- Android guarda el cursor y el `ETag`. Si no hay operaciones pendientes y ya conoce el cursor, pide el estado de forma condicional; después de un envío con cambios, usa el `ETag` de esa respuesta para el siguiente chequeo. Un 304 no vacía la base ni obliga a reconstruirla.
- Emparejar, olvidar el dispositivo o quitar la vinculación borra cursor y `ETag`. Las operaciones pendientes siguen teniendo prioridad.
- `SyncApi.kt` devuelve un `SyncReply` con las operaciones y el `ETag`; el método nuevo `syncPoll` es el que hace la petición condicional. `AppController.kt` decide entre completar el envío o solo refrescar.

Las pruebas existentes de `SyncJournalTest` siguen cubriendo la aplicación local, la reconstrucción y una operación repetida. En Rust, las pruebas de tienda existentes de idempotencia ahora cubren además la versión vieja.

## Descargar el QR de apoyo

- **Escritorio:** en Dispositivos → Ajustes, debajo del QR de Yape aparece **Descargar QR**. Guarda el PNG en `%USERPROFILE%\Downloads\astronium-apoyo-qr.png`, con `$HOME/Downloads` o la carpeta actual como alternativas, y muestra la ruta. Si no puede escribir, lo dice en la misma zona.
- **Android:** **Descargar QR** abre el selector de documentos del sistema (`CreateDocument`, `image/png`). El PNG se escribe en la carpeta y con el nombre que elija la persona. No se añaden permisos.
- No se cambió la versión, el código de versión ni el nombre de los artefactos: los binarios nuevos sustituyen a los de la release 1.0.0.

## Verificación

- `cargo test --workspace`: **44 pruebas, 0 fallos**.
- `gradlew.bat testDebugUnitTest`: **48 pruebas, 0 fallos, 1 omitida** (`LiveSyncTest`, necesita el anfitrión encendido).
- `gradlew.bat compileDebugKotlin`: correcto.
- `cargo test --workspace` y `compileDebugKotlin` se repitieron después de añadir los botones de descarga.
