# Cupo semanal flexible

Cada hábito puede seguir una programación por **días fijos** o un **cupo semanal**: un número de días entre 1 y 7 que se pueden repartir libremente de lunes a domingo. El cupo no impone qué días se practica; indica cuántos días completos necesita la semana.

## Reglas

- El hábito con cupo semanal aparece todos los días en Hoy, porque cualquier día de la semana es válido. Un día suma al cupo cuando el registro de ese día cumple la meta diaria (`is_complete`/`isComplete`): un Sí/No marcado o un hábito numérico que alcanza su objetivo.
- La semana empieza el lunes y termina el domingo. El avance es `días completos de la semana / cupo`, limitado a 1.
- Progreso usa ese avance semanal para el hábito: el porcentaje, las barras, el histograma, las series y las rachas se calculan con el cupo. Las rachas semanales cuentan **semanas consecutivas** que cumplen el cupo; las etiquetas muestran «sem.» cuando corresponde.
- En Hoy y Hábitos se muestra «N de M días esta semana» bajo el nombre.
- `weekly_target = 0` significa que el hábito usa `schedule_mask` (0 = todos los días; si no, bit por día de lunes a domingo). Al fijar un cupo semanal la máscara queda en 0, y al volver a días fijos se elige de nuevo la máscara.
- El cupo se conserva aunque el hábito esté pausado; al reanudarlo sigue vigente. Archivar, eliminar y restaurar no cambian la regla.

## Datos y sincronización

Android, Rust y el contrato comparten `weeklyTarget`/`weekly_target` y `weekly_target` en el historial. La base SQLite de Android migra a la versión 8 y la de escritorio añade la columna con `ALTER TABLE`; las copias JSON antiguas sin el campo se leen como cupo 0.

El valor viaja en `habit.upsert`, en las copias JSON y en el CSV de hábitos. Al importar una copia o reproducir el registro, el cupo se normaliza a 0–7. El historial de frecuencia y objetivo registra una instantánea cuando cambian el cupo, la máscara de días, la meta o la dirección; se conservan las últimas 30, una por fecha.

## Interfaz

- **Android:** en el diálogo de crear o editar hay chips «Días fijos», «1 por semana» … «7 por semana». Los días fijos se ocultan cuando hay cupo y aparece una frase que explica que se reparte entre lunes y domingo. Hábitos y Hoy muestran el avance del cupo; el formulario de edición incluye el historial.
- **Escritorio:** el formulario ofrece la misma fila «FRECUENCIA SEMANAL», con explicación y días fijos solo si no hay cupo. Las tarjetas y el historial adaptan su texto.

Captura de escritorio: [37-cupo-semanal.png](../design/review/desktop-0.1/37-cupo-semanal.png).

## Verificación

Se ampliaron pruebas existentes, sin añadir funciones de prueba nuevas: `astronium-core::best_streak_finds_longest_run` (Rust), `astronium-store::habit_update_archive_restore_and_delete_are_synced`, `StatsTest.bestStreakFindsLongestRun`, `SyncJournalTest.habitUpdateArchiveRestoreAndDeleteProduceOperations` y `ScreenshotSmokeTest.actionsAndDialogsWork`. Cubren el cálculo de la semana, la racha semanal, la persistencia y el payload, la copia y los chips del formulario. `cargo test -p astronium-core` (12), la tienda focalizada y `StatsTest` + `SyncJournalTest` (22) pasaron; el APK se compila y la prueba de interfaz focalizada pasa.

Los recordatorios siguen siendo diarios: el cupo no elimina avisos después de completar la semana. No hay cuota de «N horas» ni repetición varias veces al día.
