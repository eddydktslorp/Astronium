# Tema oscuro

**Estado:** tema oscuro disponible en Android y escritorio.

> Nota: desde la ronda 15 el tema oscuro se llama **Noche** y comparte Ajustes → Atmósfera con Selva, Amanecer y Río. Este documento conserva la implementación original; el estado actual está en [20-temas-curados.md](20-temas-curados.md).

## Android

- Se activa y desactiva desde **Ajustes → Tema oscuro**. La elección se guarda en preferencias locales (`astronium_ui`).
- La paleta se centraliza en `AstroTheme.kt`: `AstroPalette` define los colores del tema claro y del oscuro, y `AstroColors` los expone como propiedades reactivas.
- Al cambiar la paleta, Compose vuelve a leer los colores de las pantallas, tipografías, tarjetas, diálogos y textos.
- La variante oscura usa fondo verde bosque profundo, superficies elevadas verde petróleo, tinta cálida y acentos salvia, melocotón y dorado. Los iconos de hábito mantienen sus fondos pastel para conservar su identidad.
- Los iconos de la barra de estado y navegación se ajustan con `enableEdgeToEdge` al alternar el tema.
- La preferencia sobrevive al cierre de la actividad y al reinicio de la app.

## Verificación

- **Robolectric `ScreenshotSmokeTest`** (5 pruebas): se añadieron dos pruebas que activan el tema desde el controlador, abren Hoy y Diario, comprueban sus textos y generan capturas; otra abre Ajustes, pulsa «Tema oscuro» y comprueba que aparece «Activado».
- Capturas: [`10-hoy-oscuro.png`](../design/review/android-0.1/10-hoy-oscuro.png) y [`11-diario-oscuro.png`](../design/review/android-0.1/11-diario-oscuro.png).
- **Android:** 20 pruebas superadas y 1 optativa omitida.
- **Rust:** 23 pruebas superadas.

## Límites

- El seguimiento automático del tema del sistema está pendiente; se elige manualmente en ambos clientes.
- Algunas ilustraciones y colores decorativos usan tonos claros fijos (por ejemplo, el paisaje del diario); se mantienen como acentos visuales.
- No hay todavía un modo de contraste alto ni opciones de tamaño de letra propias.

## Escritorio

- Se activa en **Dispositivos → Apariencia → Tema oscuro**. La preferencia se guarda en `meta.dark_theme` de la base SQLite local.
- La paleta dinámica (`DesktopPalette`) reemplaza a las constantes de color anteriores; los helpers `bg()`, `ink()`, `surface()`, etc. leen la paleta activa y el estilo global de egui se reaplica al cambiar de tema.
- El cuerpo, la barra lateral, las tarjetas, los gráficos y el diario usan la paleta oscura. Los paisajes ilustrados y los colores de identidad de cada hábito conservan sus tonos originales como acentos.
- `ASTRONIUM_DARK=1` permite arrancar en oscuro para capturas y pruebas; la preferencia normal se guarda al pulsar la casilla.
- Verificación: una prueba Rust comprueba el cambio de paleta en tiempo de ejecución y se generaron capturas oscuras de Hoy, Progreso, Hábitos, Diario y Dispositivos. La captura de Dispositivos muestra la tarjeta **Apariencia** activa.
- Capturas: [`10-hoy-oscuro.png`](../design/review/desktop-0.1/10-hoy-oscuro.png), [`11-progreso-oscuro.png`](../design/review/desktop-0.1/11-progreso-oscuro.png), [`12-habitos-oscuro.png`](../design/review/desktop-0.1/12-habitos-oscuro.png), [`13-diario-oscuro.png`](../design/review/desktop-0.1/13-diario-oscuro.png) y [`14-dispositivos-oscuro.png`](../design/review/desktop-0.1/14-dispositivos-oscuro.png).
- **Rust:** 23 pruebas superadas.
