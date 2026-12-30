# Historial de frecuencia y objetivo

Cada hábito conserva una lista breve de sus cambios de programación y meta. La lista se muestra en el formulario de edición y viaja con el hábito en la sincronización y en las copias JSON.

## Qué guarda

Cada instantánea registra:

- `changed_on`: día del cambio, en formato ISO.
- `schedule_mask`: días fijos de la semana (0 significa todos los días).
- `target`: meta numérica vigente, o `null` si el hábito no tiene meta.
- `goal_direction`: `at_least` o `at_most`.

Los cambios del mismo día se fusionan en una sola instantánea con el estado más reciente. Se conservan como máximo los últimos 30 días con cambios. Editar solo el nombre, el icono, el tono, la unidad o el paso no crea una instantánea; tampoco la crea la creación inicial del hábito. Pausar, archivar, reordenar o registrar valores conserva el historial existente.

## Interfaz

En Android y escritorio, al editar un hábito con historial aparece la sección «Historial de frecuencia y objetivo», con las instantáneas de la más reciente a la más antigua. Cada línea indica fecha, frecuencia, dirección de la meta, valor y unidad; si no hay meta numérica lo dice expresamente. Un ejemplo de escritorio está en `design/review/desktop-0.1/31-historial-frecuencia-objetivo.png`.

## Sincronización y copias

El historial viaja como campo `history` dentro de `habit.upsert` y del hábito de la copia JSON. Las operaciones antiguas que no traen ese campo conservan el historial local. Las copias antiguas sin historial siguen siendo válidas. El esquema de operaciones y el de copias describen el campo; los CSV conservan su formato actual.

En SQLite, la columna `history` se añade con migraciones incrementales en ambos clientes y se guarda como arreglo JSON.

## Verificación

- `astronium-store::tests::habit_update_archive_restore_and_delete_are_synced` comprueba la fusión del mismo día, el campo `history` en la operación y en la copia, y su restauración.
- `SyncJournalTest.habitUpdateArchiveRestoreAndDeleteProduceOperations` cubre el mismo recorrido en Android.
- Las vistas del formulario se revisaron en escritorio con la captura enlazada.

No se añadieron pruebas nuevas: se ampliaron pruebas existentes para mantener la verificación focalizada.

## Límites

- El historial registra frecuencia y meta/dirección; no es una auditoría de cada edición (nombre, icono, paso, pausa o archivo).
- Las instantáneas se agrupan por día; si se cambia dos veces el mismo día solo queda el estado final.
- El formato antiguo de backup y las sincronizaciones parciales siguen funcionando: el historial es opcional.
