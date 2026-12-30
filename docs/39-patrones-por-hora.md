# Patrones por hora

Progreso muestra a qué horas del día se registran los avances del hábito numérico seleccionado. La tarjeta «Patrones por hora» usa las horas locales guardadas en cada registro y resume el periodo activo (7, 30 o 90 días).

## Qué calcula

- Seis franjas de cuatro horas: `00–03`, `04–07`, `08–11`, `12–15`, `16–19` y `20–23`.
- Cada registro con hora válida suma uno en su franja. Los registros sin hora o con un valor fuera de 0–1439 se ignoran; no se inventan horas.
- Los registros fuera del periodo elegido no cuentan. Un registro por día y hábito significa como máximo un punto por fecha.
- La barra más alta se resalta en dorado y el texto inferior indica la franja dominante y cuántos registros tiene. Si hay empate se elige la primera franja.
- Si ningún registro del periodo tiene hora, la tarjeta explica cómo añadirla y no dibuja barras.

Los cálculos están en `astronium-core` para escritorio (`AppState::habit_time_bands`) y en `Stats.kt` para Android (`AppState.habitTimeBands`). El intervalo se cuenta desde el último día del periodo hacia atrás, igual que las demás gráficas.

## Interfaz

- **Android:** la tarjeta aparece bajo «Dispersión de registros» dentro de la sección del hábito numérico elegido. Cada barra lleva su cantidad y su franja horaria; el gráfico expone una descripción semántica para lectores de pantalla con las seis franjas.
- **Escritorio:** la tarjeta se dibuja bajo la dispersión, en la columna derecha de las gráficas, y comparte los chips de selección del hábito numérico. La captura con datos está en `design/review/desktop-0.1/32-patrones-por-hora.png`.

## Verificación

- Rust: `astronium-core::tests::ratio_histogram_bins_round_down_and_counts_missing_days` comprueba las seis franjas, los límites de la ventana, la hora 1440 ignorada y una ventana de cero días.
- Android: `StatsTest.ratioHistogramBinsRoundDownAndCountMissingDays` comprueba los mismos casos.
- Escritorio: el smoke con datos aislados, `ASTRONIUM_START_SCREEN=progress` y `ASTRONIUM_PROGRESS_SCROLL=1150` generó la captura enlazada; la tarjeta se ve con las barras y la franja dominante.
- Android: `./gradlew.bat --no-daemon testDebugUnitTest --tests 'app.astronium.mobile.core.StatsTest'` pasó con la tarjeta y su descripción semántica compiladas.

No se añadieron pruebas nuevas: se ampliaron pruebas existentes.

## Límites

- Es un resumen de cuándo se registra, no una medición de cuánto dura el hábito ni una inferencia sobre la hora real de la actividad.
- La tarjeta sigue al hábito numérico elegido en la sección; los hábitos Sí/No no tienen su propia tarjeta horaria.
- Las horas son locales del dispositivo donde se guardó cada registro.
