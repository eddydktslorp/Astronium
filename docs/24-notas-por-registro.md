# Notas por registro del día

**Estado:** disponible en Android y escritorio. Una nota breve acompaña al registro de un hábito en una fecha, viaja por la sincronización y se conserva en las copias de seguridad.

## Qué cambia para la persona

- En **Hoy**, debajo de la lista de hábitos, aparece **Notas de hoy** con los hábitos que ya tienen un registro ese día. Cada fila muestra el nombre, la nota guardada o la invitación a añadir una, y un botón **Añadir** / **Editar**.
- Solo se puede escribir una nota sobre un registro existente. Si se borra el valor del día (por ejemplo con **Deshacer**), la nota también desaparece.
- Las notas admiten hasta **280 caracteres**; se recortan los espacios de los extremos y el exceso se descarta antes de guardar. Una nota vacía equivale a no tener nota.
- En escritorio la sección aparece al final de **Hoy**; en Android queda debajo de la lista de hábitos y se puede desplazar.

## Modelo y protocolo

- Rust: `AppState.log_notes: HashMap<i64, BTreeMap<NaiveDate, String>>` con `AppState::note_on(habit_id, date) -> Option<&str>`.
- Kotlin: `AppState.logNotes: Map<Long, Map<LocalDate, String>>` y `AppState.noteOn(habitId, date): String?`.
- `log.set` incluye opcionalmente `note`:
  - una cadena guarda la nota;
  - una cadena vacía o `null` la borra;
  - si la clave `note` no está en la operación, la nota existente se conserva (compatibilidad con clientes antiguos).
- `log.add` no toca la nota.
- El esquema `protocol/v1/operation.schema.json` documenta `note` en `logSet`; `protocol/v1/backup.schema.json` ya lo admitía.
- En SQLite, `habit_logs.note` es la columna existente. Android la lee y escribe; el registro local de ambos clientes incluye la nota en `log.set`.

## Sincronización y copias

- Al aplicar `log.set`, ambos clientes actualizan valor y nota en la misma transacción lógica y guardan el `op_id` aplicado.
- La reconstrucción desde el registro (`queue_baseline_operations` en Rust y `recordLocal` en Android) emite la nota cuando existe, así que un dispositivo nuevo la recibe.
- El journal local conserva las notas para los cambios hechos sin conexión.
- Al exportar, la lista `logs` de la copia JSON incluye `note` cuando está presente. Al importar se restaura. El formato antiguo sin `note` sigue funcionando.
- La exportación CSV de registros incluye la columna `note` en ambos clientes, con comillas cuando el texto contiene comas o saltos de línea.
- Al borrar un valor (`log.set` con `value: null`), el cliente y el almacén eliminan también la nota de ese día.

## Interfaz

- Android: `LogNoteDialog` reutiliza el patrón de diálogos y campos de la app; `TodayScreen` recibe `onSaveLogNote` y muestra `Notas de hoy`.
- Escritorio: el campo `log_note_drafts` conserva el texto que se está editando por hábito/día; `draw_today_notes` pinta tarjetas con la nota y los botones Añadir/Editar. El borrador se limpia al restablecer la demo o eliminar hábitos.
- Ambas vistas usan los colores de la atmósfera activa y no añaden una pantalla nueva.

## Verificación

- **Rust:** 42 pruebas del workspace (core 12, escritorio 13, protocolo 6, almacén 11). La prueba nueva `log_notes_travel_with_values_and_backups` cubre guardar nota, recorte, `log.add`, operación `log.set`, copia y restauración, y limpieza al borrar el valor.
- **Android:** 45 pruebas superadas y 1 optativa omitida en la ejecución normal; 46 con el anfitrión. `SyncJournalTest` suma una prueba, `logNotesTravelWithTheLogAndBackup`, que cubre la operación, el incremento y la exportación con nota. La captura `23-hoy-notas.png` se añadió dentro de la prueba de humo existente para no crear otra prueba.
- La sección se revisó visualmente en Android (`design/review/android-0.1/23-hoy-notas.png`) y en una ejecución de escritorio con una nota de ejemplo.
- No se añadieron nuevas pruebas de interfaz: el camino de UI se comprueba dentro de `ScreenshotSmokeTest.rendersTheFirstLocalSlice`, que ya existía.

## Límites

- No hay notas en la lista de **Hábitos** ni en el diario general: son notas del registro diario de un hábito concreto.
- No se pueden escribir notas en días futuros sin un registro, ni adjuntar varias notas al mismo registro.
- El límite de 280 caracteres se aplica en el modelo y en la interfaz; no hay formato enriquecido.
