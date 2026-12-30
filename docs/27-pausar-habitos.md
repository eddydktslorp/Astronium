# Pausar y reanudar hábitos

**Estado:** un hábito activo se puede pausar y reanudar en Android y escritorio sin perder su historial.

La pausa es distinta de archivar: el hábito sigue visible en Hábitos → **En pausa**, conserva sus registros y su configuración, pero deja de contar en Hoy, Progreso y recordatorios. Archivarlo lo aparta por completo de la vista principal; eliminarlo sí borra sus datos.

## Android

- `Habit.paused: Boolean` viaja en el payload `habit.upsert` y se guarda en la columna `paused` de SQLite (versión 4; migración que añade la columna con valor 0).
- `AstroniumRepository.setHabitPaused(id, paused)` actualiza la fila y emite `habit.upsert`; `AppController.setHabitPaused` refresca el estado.
- `Stats.activeHabits()`, la lista de Hoy, el orden de Hábitos y los recordatorios excluyen los hábitos pausados. Las notas de hoy tampoco se listan.
- En Hábitos aparece una sección **En pausa** con el nombre, icono, botón **Reanudar** y acceso a editar/archivar. El menú de acciones de un hábito no archivado añade **Pausar hábito** o **Reanudar hábito**.
- Un hábito archivado que estaba pausado sigue archivado; al restaurarlo conserva su pausa hasta pulsar Reanudar.
- Las copias JSON y CSV incluyen `paused`; importar una copia restaura el estado. El journal y la reconstrucción de un cliente también lo conservan.

## Escritorio

- `Habit.paused: Boolean` en `astronium-core`; `AppState::active_habits()` excluye los pausados.
- La tabla `habits` tiene `paused INTEGER NOT NULL DEFAULT 0`, con migración para bases anteriores.
- `Repository::set_habit_paused` actualiza la fila y registra un `habit.upsert`; la exportación, la importación y la reconstrucción desde el journal lo conservan.
- En Hábitos se añade el botón **Pausar** por hábito activo y una sección **En pausa** con **Reanudar** y **Archivar**. La lista de Hoy, el progreso y los recordatorios ignoran los pausados.

## Verificación

- Rust: la prueba existente `habit_update_archive_restore_and_delete_are_synced` ahora comprueba que un hábito pausado deja de estar activo, que el payload lleva `paused: true` y que al reanudarlo vuelve a estar activo. El comando focalizado `cargo test -p astronium-store habit_update_archive_restore_and_delete_are_synced` pasó.
- Android: se amplió la prueba existente `SyncJournalTest.habitUpdateArchiveRestoreAndDeleteProduceOperations` con la pausa y su payload; `SyncJournalTest` pasó y la compilación Kotlin quedó correcta.
- Escritorio: captura del ejecutable real con Hábitos activos, la sección **En pausa** y Archivados: [`28-habitos-pausa.png`](../design/review/desktop-0.1/28-habitos-pausa.png).
- No se añadieron clases ni suites de prueba nuevas.

## Límites

- La pausa no elimina registros del periodo pausado ni los oculta en el historial.
- No hay fechas de inicio y fin de pausa ni histórico de pausas; para recuperar el foco más adelante está Archivar.
