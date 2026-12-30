# Hora y etiquetas por registro de hábito

Cada avance de un hábito puede guardar, además del valor y la nota breve, una hora local y una lista de etiquetas. Las dos cosas son opcionales y se editan desde «Notas de hoy» en escritorio y desde «Detalles del registro» en Android.

## Qué guarda

- `time_minutes`: minutos desde medianoche, entre 0 y 1439. En la interfaz se escribe como `HH:MM`; `09:30` se guarda como 570.
- `tags`: hasta cinco etiquetas distintas, cada una de 1 a 24 caracteres. Se normalizan a minúsculas, sin `#` inicial y sin los separadores `,`, `|` ni espacios. Se ordenan alfabéticamente antes de guardar.
- `note`: sigue siendo la nota breve de hasta 280 caracteres.

Cambiar solo el valor de un registro conserva nota, hora y etiquetas. Borrar el valor elimina el registro completo. Guardar detalles reemplaza los tres campos; en Android, si se deja la hora vacía se borra y si se dejan las etiquetas vacías se borran. En escritorio el mismo formulario permite corregir nota, hora y etiquetas antes de pulsar «Guardar».

## Interfaz

- **Android:** «Notas de hoy» abre «Detalles del registro» si el registro ya tiene nota, hora o etiquetas. El diálogo tiene campos de nota, hora y etiquetas, muestra un error si la hora no es válida y permite cerrar sin cambios. En la tarjeta del día se muestra una línea como `09:30 · #calma #noche`.
- **Escritorio:** «Notas de hoy» añade, bajo la nota, dos campos (`HH:MM` y etiquetas separadas por comas o espacios). Si la hora no está entre 00:00 y 23:59 se muestra un error y no se guarda nada.

La captura de escritorio de la tarjeta «Patrones por hora» está en `design/review/desktop-0.1/32-patrones-por-hora.png`.

## Sincronización, copias y esquema

- `log.set` y `log.add` incluyen `time_minutes` y `tags`. En una operación, omitirlos conserva el valor actual; `time_minutes: null` o `tags: null`/`[]` los borra. Las operaciones antiguas siguen siendo válidas.
- `log.set` de una nota, o de solo el valor, conserva la hora y las etiquetas existentes porque el repositorio y la tienda hacen una fusión sobre el registro actual.
- Las copias JSON incluyen los campos en cada registro; las copias antiguas sin ellos se importan con valores vacíos. El CSV de registros termina con `habit_id,date,value,note,time_minutes,tags`.
- Los esquemas `protocol/v1/operation.schema.json` y `protocol/v1/backup.schema.json` describen los campos opcionales.
- SQLite añade `time_minutes` y `tags` a `habit_logs` mediante migraciones incrementales en ambos clientes.

## Verificación

- Rust: `astronium-store::tests::log_notes_travel_with_values_and_backups` comprueba guardar y conservar los campos al cambiar solo la nota, el viaje en `log.add`, la operación, la copia JSON, la restauración y la exportación CSV. Pasó con `cargo +stable-x86_64-pc-windows-gnu test -p astronium-store log_notes_travel_with_values_and_backups`.
- Android: `SyncJournalTest.logNotesTravelWithTheLogAndBackup` cubre el mismo recorrido con `setLogDetails`, `setLogNote`, `addStep`, la operación `log.set`, la copia JSON/ZIP y el CSV. Pasó con `./gradlew.bat --no-daemon testDebugUnitTest --tests 'app.astronium.mobile.data.SyncJournalTest'`.
- Los esquemas y las pruebas existentes de protocolo/escritorio de CSV pasaron tras actualizar sus expectativas.

No se añadieron pruebas nuevas: se ampliaron las pruebas focalizadas existentes.

## Límites

- La hora es local del dispositivo que registra; no se convierte entre zonas horarias.
- Las etiquetas de un registro de hábito son independientes de las etiquetas de las páginas del diario.
- El CSV de hábitos y las copias cifradas no cambian de formato; las copias cifradas contienen el JSON con los nuevos campos.
