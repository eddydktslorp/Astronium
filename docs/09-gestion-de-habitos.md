# Editar, archivar, restaurar y eliminar hábitos

**Estado:** implementado en escritorio y Android, con registro de operaciones para sincronizar los cambios.

## Escritorio

- Cada tarjeta de Hábitos tiene ahora los botones **Editar** y **Archivar**.
- Editar abre el mismo formulario de alta, precargado con nombre, tipo, unidad, meta, paso, icono y color. Al guardar se conservan los registros históricos.
- Archivar oculta el hábito de Hoy y Progreso sin borrar su historial. Aparece en la sección **Archivados**.
- En Archivados se puede **Restaurar** o pedir **Eliminar**; la eliminación exige una confirmación explícita y avisa de que se borrarán todos los registros en el dispositivo y en el Android vinculado al sincronizar.

## Android

- Cada tarjeta de Hábitos incluye el enlace **Editar o archivar**.
- Abre un diálogo con las opciones Editar, Archivar/Restaurar y Eliminar definitivamente.
- El editor reutiliza el formulario de alta con los valores actuales. Si se cambia el tipo, se conserva el icono y el color; el paso se adapta cuando corresponde.
- Los hábitos archivados aparecen al final en una sección aparte; desde allí se restauran o eliminan.
- Eliminar pide una confirmación y avisa de que los registros se borrarán.

## Semántica de sincronización

- **Editar:** `habit.upsert` con el mismo UUID y los campos nuevos.
- **Archivar:** `habit.upsert` con `archived: true`; conserva los registros.
- **Restaurar:** `habit.upsert` con `archived: false`.
- **Eliminar:** `habit.delete` con el UUID. El hábito y sus registros se borran en local; el anfitrión aplica el borrado al recibir la operación y el tombstone queda en el registro. Los demás Android lo aplican al reconstruir su estado.
- Que un hábito archivado siga existiendo permite que sus operaciones de diario/registros anteriores no queden huérfanas; los borrados definitivos sí eliminan también `habit_logs`.

Los formularios de edición no tocan las fechas ni los valores de los registros existentes. Los datos de ejemplo conservan sus UUID.

## Verificación

- **Rust:** 23 pruebas superadas. La prueba `habit_update_archive_restore_and_delete_are_synced` edita un hábito, lo archiva, lo restaura, lo elimina y comprueba que las operaciones se aplican en un anfitrión limpio y que sus registros desaparecen.
- **Android:** 20 pruebas superadas y 1 optativa omitida. La prueba `habitUpdateArchiveRestoreAndDeleteProduceOperations` comprueba la edición, el archivado, la restauración, el borrado y las operaciones generadas.
- El escritorio renderiza los botones Editar/Archivar en la captura actualizada [`04-habits.png`](../design/review/desktop-0.1/04-habits.png).
- **Emulador real Android 17 / API 37, anfitrión Rust real:** edité «Leer 20 minutos» a «Leer 20 minutos 2» desde el diálogo, sincronicé y el anfitrión mostró el nombre nuevo (`seq 636`, `habit.upsert`). Después lo archivé: desapareció de la lista activa y apareció en Archivados. Desde Archivados lo eliminé con confirmación: las operaciones pendientes pasaron a 2, sincronicé y el anfitrión quedó con 5 hábitos (sin «Leer»), sin registros huérfanos y con `habit.delete` como última operación (`seq 638`).

## Límites

- Si dos dispositivos editan el mismo hábito sin conexión, el orden del registro del anfitrión decide el resultado; no hay todavía una UI de resolución de conflictos para hábitos.
- Un `habit.upsert` posterior al borrado puede recrear el UUID si otro dispositivo lo envía; está previsto endurecer la lógica de tombstones para impedir resurrecciones accidentales.
- El icono y el color se conservan al editar; todavía no hay un selector visual para cambiarlos.
