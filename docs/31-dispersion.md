# Dispersión de registros en Progreso

Progreso añade una tarjeta **Dispersión de registros** para el hábito numérico seleccionado en la sección de distribución. Cada punto representa un día del periodo que tiene un valor registrado; los días sin registro no se inventan como cero. El eje horizontal va del primer día de la ventana a hoy y el vertical usa el valor registrado, con margen para que los puntos no toquen el borde. Una línea dorada marca el objetivo del hábito y el contador indica cuántos días aportan datos. Si no hay valores, la tarjeta lo explica en lugar de dibujar una gráfica vacía.

La gráfica acompaña a las lecturas existentes (patrón semanal, distribución por nivel y racha) y respeta el selector de periodo y de hábito. En hábitos Sí/No o de duración no aparece porque no tienen un valor numérico que dispersar. En Android se dibuja con Compose `Canvas`; en escritorio con el pintor inmediato de `egui`.

## Implementación

- `astronium-core`: `AppState::habit_scatter_points(habit, days, end_date)` devuelve `(índice, valor)` para cada fecha con registro dentro de la ventana.
- Android `Stats.kt`: `habitScatterPoints(habit, days, endDate)` hace el mismo cálculo con `LocalDate`.
- Android `ProgressScreen.kt`: `HabitScatterCard` se muestra dentro de `HabitDistributionSection`, debajo del histograma.
- Escritorio `main.rs`: `draw_scatter_card` se dibuja debajo de `draw_distribution_card` en `draw_progress`.

## Verificación

- Las pruebas existentes `ratio_histogram_bins_round_down_and_counts_missing_days` (Rust) y `ratioHistogramBinsRoundDownAndCountMissingDays` (Android) comprueban también los puntos, incluido el caso de cero días. No se añadieron funciones de prueba nuevas.
- `cargo +stable-x86_64-pc-windows-gnu test --workspace --quiet`: 42 superadas.
- `./gradlew.bat --no-daemon testDebugUnitTest`: 45 superadas y 1 `LiveSyncTest` omitida.
- Captura Android: [`design/review/android-0.1/26-progreso-dispersion.png`](../design/review/android-0.1/26-progreso-dispersion.png).

## Límites

La dispersión muestra valores observados, no una predicción ni una relación estadística entre variables. No hay zoom, selección de punto ni tooltip; el detalle exacto de cada día sigue en el historial del hábito. La ventana se controla con el selector de periodo de Progreso.
