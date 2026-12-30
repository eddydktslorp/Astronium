# Reordenar hábitos

**Estado:** los hábitos activos se pueden mover hacia arriba o hacia abajo en Android y escritorio.

El orden ya formaba parte del modelo (`position`) y viajaba en cada `habit.upsert`, pero no había forma de cambiarlo desde la interfaz. Ahora el orden se edita sin tocar nombres, registros ni recordatorios.

## Comportamiento

- Solo se reordenan los hábitos activos; los archivados conservan su posición.
- En Android, cada tarjeta de Hábitos muestra **Subir** y **Bajar** según dónde esté. En escritorio son dos botones junto a las acciones de la tarjeta.
- El primer hábito no ofrece Subir y el último no ofrece Bajar. Mover fuera de los límites no crea operaciones.
- El intercambio actualiza `position` en ambos hábitos dentro de una transacción en Android y registra un `habit.upsert` por cada uno. En Rust se actualizan ambas filas y se emiten las dos operaciones en el diario local.
- Al sincronizar, el otro cliente aplica los `habit.upsert` y reconstruye el mismo orden. Los identificadores, registros y estadísticas no cambian.
- El orden es el de la lista de Hoy y el de las tarjetas de Hábitos; las consultas ya ordenaban por `position ASC, id ASC`.

## Implementación

- Rust: `Repository::move_habit(habit_id, delta) -> rusqlite::Result<bool>` en `desktop/crates/astronium-store/src/lib.rs`; devuelve `false` si el movimiento no es posible.
- Android: `AstroniumRepository.moveHabit(habitId, delta)` en `data/AstroniumRepository.kt`; `AppController.moveHabit` refresca el estado y `HabitsScreen` recibe `onMoveHabit`.
- Escritorio: el bucle de Hábitos añade botones Subir/Bajar y llama a `repo.move_habit`; tras un movimiento correcto se recarga el estado.

## Verificación

- Rust: `habit_order_moves_up_down_and_replays_in_another_client` comprueba que los extremos no se mueven, que subir el segundo intercambia posiciones, que se generan exactamente dos `habit.upsert` y que otro repositorio reconstruye el mismo orden al reaplicarlos. Total del workspace: **41 pruebas** (core 12, escritorio 13, protocolo 6, almacén 10).
- Android: `habitOrderCanBeMovedAndReplayedFromOperations` comprueba el mismo recorrido, que los extremos no generan cambios, que hay exactamente dos operaciones nuevas y que la reconstrucción desde el registro conserva el orden. `SyncJournalTest` suma 9 pruebas; la suite normal queda en **44 superadas y 1 omitida** (45 con el anfitrión).
- Capturas: [`04-habitos.png`](../design/review/android-0.1/04-habitos.png) y [`26-habitos-reordenar.png`](../design/review/desktop-0.1/26-habitos-reordenar.png).

## Límites

- El orden es un intercambio por pasos, no arrastrar y soltar.
- No se reordenan hábitos archivados ni se cambia el orden desde las tarjetas de Hoy.
- El orden se sincroniza, pero la interfaz de los dos clientes lo muestra después de la siguiente sincronización, como el resto de cambios.
