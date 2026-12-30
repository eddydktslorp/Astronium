# Paridad de los CSV con el modelo actual

**Estado:** las exportaciones CSV de ambos clientes incluyen ya los campos de las funciones recientes: la nota de cada registro y el estado de pausa de cada hábito.

## Qué cambió

- **Android · registros:** el CSV `astronium-registros.csv` pasa de `habit_id,date,value` a `habit_id,date,value,note`. La nota se escapa igual que el resto de textos (comillas, comas y saltos de línea).
- **Escritorio · hábitos:** el CSV de hábitos añade la columna final `paused`, después de `archived`, para que la exportación no pierda el estado que ya guardaba el modelo y la copia JSON.
- El escritorio ya exportaba `note` en los registros; Android ya exportaba `photo_ids` y etiquetas del diario. No se cambió el formato de importación JSON ni las copias de seguridad.

## Por qué importa

- Las notas de un registro y la pausa de un hábito son datos de la persona: el CSV legible debe contenerlos para no perderlos al revisar la exportación fuera de la app.
- La prueba existente de Android ahora escribe una nota antes de exportar y comprueba que la cabecera del CSV la incluye y que el texto aparece en la fila.
- La prueba existente de escritorio comprueba que la cabecera de hábitos termina en `archived,paused`.

## Verificación

- `cargo +stable-x86_64-pc-windows-gnu test -p astronium-desktop csv_exports_escape_and_snapshot_round_trips`: 1 pasada.
- `./gradlew.bat --no-daemon testDebugUnitTest --tests 'app.astronium.mobile.data.SyncJournalTest'`: correcto.
- No se añadieron pruebas nuevas ni se ejecutaron suites completas en esta ronda; los contadores siguen en 42 pruebas Rust y 45 superadas + 1 omitida en Android.

## Límites

- La importación de CSV no existe: los CSV son de lectura/exportación. La restauración completa sigue siendo la copia JSON.
- Los nombres de columna son estables para esta versión; una futura importación CSV deberá tenerlos en cuenta.
