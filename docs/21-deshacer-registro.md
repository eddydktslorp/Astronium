# Deshacer el último registro

**Estado:** al marcar, desmarcar o sumar un hábito en Hoy, Android y escritorio ofrecen «Deshacer» y restauran el valor que había antes de esa acción.

## Qué hace

- El controlador guarda en memoria un único **último cambio**: hábito, fecha, nombre y valor anterior (`Double?`, donde `null` significa «ese día no tenía registro»).
- Tras una suma numérica, la tarjeta «ÚLTIMO CAMBIO» dice, por ejemplo, «Beber agua · volverá a 6»; al pulsar «Deshacer» vuelve a 6.
- Tras marcar un Sí/No, deshacer lo deja sin registro. Tras desmarcarlo, deshacer restaura el 1 anterior.
- Solo se deshace la última acción de la sesión: un registro nuevo sustituye la oportunidad anterior, y al deshacer la tarjeta desaparece. No se apila un historial de varios pasos.
- El valor se escribe con `log.set` absoluto (o con `value: null` para vaciar el día), igual que el resto de la sincronización. Por ello la reversión viaja por el diario de operaciones y respeta los UUID; no es un estado local fuera del journal.

## Android

- `AstroniumRepository.setLogValue(habitId, day, value)` centraliza el borrado/actualización de `habit_logs` y registra `log.set`; `setCheck` delega en él.
- `AppController.toggleHabit` captura `state.valueOn(...)` antes de actuar y guarda un `LogUndo`. `undoLastLog()` comprueba que el hábito siga existiendo, restaura `previousValue`, limpia la tarjeta y llama a `refresh()`.
- `TodayScreen` recibe `lastUndo` y `onUndo`, y muestra una `AstroCard` «ÚLTIMO CAMBIO» debajo de la portada con el texto del valor y el enlace táctil «Deshacer».
- Pruebas: `SyncJournalTest.logSetCanRestoreThePreviousValueAndClearTheDay` comprueba 7 → 6 → sin valor y la última operación `log.set` con `value: null`; `ScreenshotSmokeTest.undoRestoresThePreviousValueForNumericAndCheckHabits` prueba la tarjeta y la reversión en hábitos numéricos y Sí/No, y genera [`22-hoy-deshacer.png`](../design/review/android-0.1/22-hoy-deshacer.png).

## Escritorio

- `Repository::set_log_value(habit_id, day, Option<f64>)` actualiza o borra `habit_logs` y registra `log.set`; `set_check` lo reutiliza.
- `AstroniumApp.toggle_habit` guarda un `LogUndo` solo si la escritura tuvo éxito. `undo_last_log` consume ese estado, llama a `set_log_value` y recarga el estado.
- `draw_today` pinta la tarjeta «ÚLTIMO CAMBIO» después de la portada, con el hábito, el valor de retorno y el botón «Deshacer».
- La prueba de almacén `set_log_value_can_restore_a_previous_value_or_clear_it` cubre la restauración y el vaciado en SQLite y el diario.

## Verificación

- **Rust:** 39 pruebas del workspace; `astronium-store` 8, `astronium-desktop` 13, `astronium-core` 12 y `astronium-protocol` 6.
- **Android:** 42 pruebas superadas y 1 optativa omitida en la ejecución normal (43 con anfitrión); `SyncJournalTest` 7 y `ScreenshotSmokeTest` 9.

## Límites

- El recuerdo de lo que se puede deshacer es de la sesión actual: cerrar o reiniciar la app lo pierde, aunque el último valor registrado permanece guardado y sincronizado.
- No hay historial multinivel ni «Rehacer».
