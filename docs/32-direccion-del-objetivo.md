# Dirección del objetivo numérico

Los hábitos numéricos pueden medirse como **al menos** o **como máximo**. La primera es la dirección histórica y sigue siendo la predeterminada; la segunda sirve para límites como «dormir como máximo 8 horas» o «tomar como máximo 2 cafés».

## Interfaz

- **Android:** al elegir un modo numérico en Nuevo hábito o Editar hábito aparece «Dirección del objetivo» con los chips «Al menos» y «Como máximo». La tarjeta de Hábitos muestra «máx. N unidad» cuando corresponde y «meta N unidad» o «al menos N unidad» en el caso predeterminado.
- **Escritorio:** el formulario muestra la misma fila de chips para cantidad, duración y escala. Subtítulos y detalle de la tarjeta usan «máx. N unidad» cuando la dirección es como máximo.
- Los hábitos Sí/No no muestran la opción y se guardan siempre como «al menos», sin cambiar su semántica de cumplimiento.

## Reglas de cumplimiento

Con una meta `objetivo > 0`:

- **Al menos:** se completa si `valor >= objetivo`; el avance es `min(1, valor / objetivo)`.
- **Como máximo:** se completa si `valor <= objetivo + 0.000001`; el avance es `1` mientras `valor <= objetivo` y, si se excede, `objetivo / valor`. Así un registro de 10 con máximo 8 vale 0,8 y no se premia registrar cantidades enormes.
- Sin meta, se conserva la regla anterior: positivos para hábitos Sí/No y el avance y completitud numéricos que ya usaban validación de rango.

Cambiar la dirección no borra ni reescribe registros: el historial se reevalúa con la dirección elegida al calcular estadísticas y gráficas.

## Modelo, sincronización y copias

- Rust: `GoalDirection` (`AtLeast` → `at_least`, `AtMost` → `at_most`) en `astronium-core`; `Habit.goal_direction` con valor por defecto, usado por `is_complete` y `completion_ratio`.
- Android: `GoalDirection` (`AT_LEAST`, `AT_MOST`) y `Habit.goalDirection`; las mismas reglas en `Stats.kt`.
- **SQLite:** columna `goal_direction TEXT NOT NULL DEFAULT 'at_least'`; Android sube a la versión 6 y añade la columna al migrar, y escritorio la añade al abrir una base anterior.
- **Operaciones:** `habit.upsert` incluye `goal_direction` con enum `at_least`/`at_most`. Una operación antigua sin el campo se aplica como `at_least`.
- **Copias JSON:** cada hábito incluye el campo; el esquema lo documenta y las copias antiguas se importan con el valor por defecto. La exportación CSV de hábitos añade la columna `goal_direction` al final. Las copias y la sincronización no alteran la dirección de otros campos.

## Verificación

- Rust focalizado: `completion_rules_differ_for_check_and_numeric` (ampliada con el caso como máximo) y `habit_update_archive_restore_and_delete_are_synced` (estado, operación, copia JSON e importación con dirección como máximo). Ambas pruebas existentes pasan.
- Android focalizado: `StatsTest` y `SyncJournalTest` completos pasan tras ampliar sus pruebas existentes con las reglas y la ida y vuelta por el journal y la copia JSON. No se añadieron pruebas nuevas ni se cambió el recuento total: 42 en Rust y 45 superadas + 1 optativa omitida en Android.
- Prueba de humo Android: el diálogo Nuevo hábito cambia a Numérico, muestra «Dirección del objetivo» y permite elegir «Como máximo». El diálogo se revisó también en el emulador Android 17/API 37 con captura real.
- Escritorio: formulario verificado con el hook `ASTRONIUM_OPEN_ADD_HABIT=numeric` (modo Cantidad, meta 8 y «Como máximo» seleccionados). Captura en `design/review/desktop-0.1/30-direccion-objetivo.png`; Android en `design/review/android-0.1/27-nuevo-habito-direccion.png`.

## Límites

- No hay metas negativas ni direcciones fuera de «al menos» y «como máximo».
- La dirección se guarda por hábito, no se deriva del tipo de unidad.
- No se añadió una regla de compensación o bonificación por valores superiores: por encima del máximo el avance cae y el hábito no se marca como cumplido.
