# Lecturas locales del progreso

## Qué añade

En **Progreso**, debajo de las cifras principales, ambos clientes muestran ahora una sección **«Lecturas locales»**. Son frases breves calculadas con los registros que ya están en el dispositivo: no consultan internet, no usan modelos ni servicios externos y no hacen recomendaciones médicas.

La tarjeta se titula **«Lo que dicen tus datos»** y lleva el pie «Frases derivadas de tus registros con reglas locales.».

## Reglas

Las dos implementaciones aplican las mismas reglas sobre el periodo seleccionado (7, 30 o 90 días) y la misma fecha final:

1. **Periodo sin datos.** Si no hay días con registro en el periodo, se muestra solo:
   «Aún no hay registros en este periodo. Cuando empieces a registrar, aquí verás lecturas de tu ritmo.»
2. **Comparación de la última semana.** Se compara la constancia de los últimos 7 días con la de los 7 días inmediatamente anteriores. Solo aparece si hubo algún registro en la semana anterior y la diferencia redondeada es de al menos 5 puntos:
   - «En los últimos 7 días mejoraste N puntos frente a los 7 anteriores.»
   - «En los últimos 7 días bajaste N puntos frente a los 7 anteriores.»
3. **Días fuertes y flojos.** Se promedian los ratios diarios de cada día de la semana dentro del periodo. Si la diferencia entre el mejor y el peor es de al menos 5 puntos porcentuales, se muestra:
   «Tu día más fuerte es el viernes: 88%. El que más te cuesta, el sábado: 80%.»
   Los empates se resuelven por orden de lunes a domingo.
4. **Hábito más constante.** Se elige el hábito activo con mayor porcentaje de cumplimiento a lo largo del periodo. Si hay empate gana el primero. Se muestra:
   «Tu hábito más constante es «Meditar 5 minutos»: 97% en el periodo.»
5. Se muestran como máximo **tres** lecturas. Las frases de tendencia usan siempre 7 días, aunque el selector esté en 30.

Un periodo de un solo día o con todos los días de la semana iguales no genera una lectura de días fuertes y flojos. Un hábito de tipo Sí/No se mide como 0% o 100%.

## Implementación

- Rust: `AppState::local_insights(&self, days: usize, end_date: NaiveDate) -> Vec<String>` en `desktop/crates/astronium-core/src/lib.rs`. Reutiliza `days_with_any_record`, `consistency`, `previous_consistency`, los ratios diarios y `habit_completion_rate`. No añade dependencias.
- Kotlin: `AppState.localInsights(days: Int, endDate: LocalDate = today): List<String>` en `android/app/src/main/java/app/astronium/mobile/core/Stats.kt`, con las mismas reglas, textos y empates.
- Android: `LocalInsightsCard` en `ProgressScreen.kt`, justo debajo de las tres cifras principales.
- Escritorio: `draw_local_insights` en `desktop/crates/astronium-desktop/src/main.rs`, dentro de `draw_progress` y antes de las gráficas. Usa los colores y la tipografía del tema activo, también en modo oscuro.

## Pruebas

- Rust (`astronium-core`): `local_insights_report_weekday_gap_and_strongest_habit`, `local_insights_compare_last_week_with_the_previous_one`, `local_insights_have_a_kind_empty_state`.
- Kotlin (`StatsTest`): `localInsightsReportWeekdayGapAndStrongestHabit`, `localInsightsCompareLastWeekWithThePreviousOne`, `localInsightsHaveAKindEmptyState`.
- En total, el workspace queda en **36 pruebas Rust** (core 12, desktop 11, protocol 6, store 7). Android queda en **38 superadas y 1 optativa omitida** en la ejecución normal (39 al levantar el anfitrión).

## Capturas

- Android: [`design/review/android-0.1/16-progreso-lecturas.png`](../design/review/android-0.1/16-progreso-lecturas.png) y el patrón semanal actualizado en [`12-progreso-patron-semanal.png`](../design/review/android-0.1/12-progreso-patron-semanal.png).
- Escritorio: [`design/review/desktop-0.1/20-progreso-lecturas.png`](../design/review/desktop-0.1/20-progreso-lecturas.png) y [`21-progreso-lecturas-oscuro.png`](../design/review/desktop-0.1/21-progreso-lecturas-oscuro.png).

## Límites

- Las frases describen el periodo actual; si cambia el rango, cambia lo que dicen.
- El porcentaje de los hábitos usa el objetivo actual y el número de días elegido, igual que las demás gráficas.
- Solo hay tres lecturas como máximo y no se guardan como notas ni se sincronizan.
- No hay análisis de sentimientos, predicciones ni textos generados: son plantillas con reglas locales.
