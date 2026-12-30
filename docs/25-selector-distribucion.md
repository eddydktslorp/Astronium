# Selector de hábito para la distribución

**Estado:** la tarjeta «Distribución por nivel» de escritorio permite elegir entre los hábitos numéricos activos, igual que Android.

## Qué cambia

- En **Progreso → Distribución por nivel**, cuando hay más de un hábito numérico activo aparecen chips con sus nombres sobre la tarjeta.
- El chip activo se resalta y el gráfico se recalcula para ese hábito en el periodo seleccionado (7, 30 o 90 días).
- Si el hábito elegido se archiva o se borra, la vista cae al primer hábito numérico activo.
- La selección vive en memoria mientras la app está abierta; no se guarda en la base ni viaja por la sincronización. Android mantiene su propio selector.
- No cambian el modelo de datos, las operaciones, las copias ni las fórmulas de `habit_ratio_histogram`.

## Implementación

- `AstroniumApp.distribution_habit_id: Option<i64>` guarda la elección de la sesión de escritorio.
- Al comienzo de `draw_progress` se valida contra los hábitos numéricos activos y se cae al primero si no hay una elección válida.
- Los chips usan `choice_chip` dentro de `ui.horizontal_wrapped` con un ancho de 150 px; el resultado se pasa a `draw_distribution_card(ui, &state, days, selected_habit)`.
- Android ya ofrecía el mismo selector con `SelectableChip` en `HabitDistributionSection`.

## Verificación

- Compilación debug correcta.
- Captura revisada: [`../design/review/desktop-0.1/26-progreso-selector-distribucion.png`](../design/review/desktop-0.1/26-progreso-selector-distribucion.png). Se ven los chips «Leer 20 minutos» (activo), «Beber agua» y «Meditar 5 minutos», y la distribución corresponde al hábito activo.
- Sin pruebas nuevas para este cambio: se apoyó en la compilación y la captura de la app real. El total vigente es Rust 42 y Android 45 superadas + 1 optativa omitida.

## Límite

- La tarjeta puede quedar parcialmente por debajo del primer cuadro de 1080 px; la pantalla de Progreso se desplaza.
