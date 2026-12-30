# Gráficas avanzadas de Progreso

**Estado:** patrón semanal y distribución por nivel de cumplimiento en Android y escritorio.

## Qué añade

- **Patrón semanal:** una barra por día de la semana (L–D) con la constancia media de la ventana seleccionada (7, 30 o 90 días). Cada barra promedia solo las fechas de ese día de la semana que entran en la ventana. El día más alto se resalta en dorado y se nombra al pie («Tu día más fuerte: …»).
- **Distribución de tus días:** para un hábito numérico activo (cantidad, duración o escala) reparte los días del periodo en cinco niveles de cumplimiento: 0–24 %, 25–49 %, 50–74 %, 75–99 % y 100 % o más del objetivo. Los días sin registro también cuentan, dentro del primer nivel. Se muestra el total de días, el número de días en cada nivel y lo más habitual.
- En Android y escritorio, el hábito de la distribución se elige con chips horizontales entre los hábitos numéricos activos. En escritorio se muestran sobre la tarjeta de distribución; si no hay elección guardada o el hábito ya no está activo, se usa el primero.
- Ambas gráficas respetan el selector de periodo y el tema claro u oscuro. No cambian el modelo de datos, la sincronización ni las copias de seguridad: se calculan al vuelo desde los registros existentes.

## Cálculo

- Rust (`astronium-core`):
  - `AppState::weekday_consistency(&self, days: usize, end_date: NaiveDate) -> [f64; 7]`
  - `AppState::habit_ratio_histogram(&self, habit: &Habit, days: usize, end_date: NaiveDate) -> [usize; 5]`
- Android (`core/Stats.kt`):
  - `AppState.weekdayConsistency(days: Int, endDate: LocalDate = today): List<Double>`
  - `AppState.habitRatioHistogram(habit: Habit, days: Int, endDate: LocalDate = today): List<Int>`
- El índice 0 de la semana es lunes. Un ratio exactamente en el límite (0,25, 0,5, 0,75) sube al siguiente nivel; `1,0` o más cae en el último. Son funciones puras y deterministas, cubiertas con pruebas propias.
- La interfaz dibuja las barras con los componentes visuales existentes: tarjetas y chips en Android; tarjetas y `painter` de egui en escritorio. No se añadieron dependencias.

## Capturas

- Android, patrón semanal: [`12-progreso-patron-semanal.png`](../design/review/android-0.1/12-progreso-patron-semanal.png).
- Android, distribución: [`13-progreso-distribucion.png`](../design/review/android-0.1/13-progreso-distribucion.png).
- Escritorio: [`17-progreso-graficas.png`](../design/review/desktop-0.1/17-progreso-graficas.png).
- Escritorio en tema oscuro: [`18-progreso-graficas-oscuro.png`](../design/review/desktop-0.1/18-progreso-graficas-oscuro.png).

## Verificación

- **Rust:** 28 pruebas superadas en el workspace; incluye `weekday_pattern_averages_only_matching_days` y `ratio_histogram_bins_round_down_and_counts_missing_days` en `astronium-core`.
- **Android:** 26 pruebas superadas y 1 optativa omitida; incluye las dos pruebas nuevas de `StatsTest` y `advancedProgressChartsRender` en `ScreenshotSmokeTest` (capturas reales Robolectric de ambas gráficas).
- Captura de escritorio generada y revisada con `ASTRONIUM_START_SCREEN=progress EFRAME_SCREENSHOT_TO=…`.

## Límites

- En escritorio la elección del hábito para la distribución vive en memoria mientras la app está abierta; al reiniciar vuelve al primer hábito numérico activo. No se sincroniza con el móvil.
- Las gráficas no tienen tooltips ni etiquetas por fecha individual; muestran porcentajes por día de la semana y conteos por nivel.
- El porcentaje por nivel usa el objetivo actual del hábito. Si se cambia el objetivo, los registros anteriores se reinterpretan con el nuevo valor.
