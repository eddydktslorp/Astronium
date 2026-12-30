# Atmósferas curadas

**Estado:** cuatro atmósferas disponibles en Android y escritorio: Selva, Amanecer, Río y Noche.

El objetivo es que Astronium se sienta propio sin convertirse en un editor de temas: hay cuatro paletas botánicas coherentes, se aplican a toda la interfaz y la elección queda solo en el dispositivo. El antiguo tema oscuro pasa a ser **Noche** y el tema claro original, **Selva**.

| Atmósfera | Carácter | Acento principal |
| --- | --- | --- |
| Selva | Verde bosque y papel cálido; la atmósfera original | `#245C4A` |
| Amanecer | Terracota y crema; una mañana lenta | `#934B37` |
| Río | Azul petróleo y niebla fría | `#1E6170` |
| Noche | Verde bosque profundo con tinta cálida | `#94C6A6` |

## Android

- `AstroThemeChoice` enumera las cuatro opciones con su etiqueta y si es oscura.
- `AstroPalette` / `AstroColors` conservan los mismos nombres de rol para todas las pantallas; `AmanecerPalette` y `RioPalette` se suman a las paletas Selva y Noche existentes.
- `applyAstroniumTheme(theme)` escoge paleta y fondo; la sobrecarga con booleano se mantiene para no romper llamadas anteriores.
- `AppController.themeChoice` es la fuente de verdad. Se guarda en las preferencias locales `astronium_ui` como `theme_choice`; también se escribe el antiguo `dark_theme` por compatibilidad.
- Ajustes presenta dos filas de chips (Selva/Amanecer y Río/Noche) y una descripción corta de la atmósfera elegida. Las barras del sistema siguen el modo oscuro de la opción.
- La tarjeta grande de Progreso usa los roles `HeroStart`, `HeroMid` y `HeroEnd` de la atmósfera; el resto de tarjetas e ilustraciones conserva su lenguaje visual.
- `ScreenshotSmokeTest` abre Ajustes, elige Noche y Amanecer, comprueba el estado y genera capturas de Hoy, Diario y Progreso con Amanecer y Río.

## Escritorio

- `DesktopTheme` enumera Selva, Amanecer, Río y Noche; `DesktopPalette` incluye las paletas y el color de selección de cada atmósfera.
- `DESKTOP_THEME` es un `AtomicU8` con la atmósfera activa. `set_desktop_theme` reconstruye `Visuals` y reaplica los estilos; `desktop_palette()` alimenta todas las vistas.
- Dispositivos → Apariencia ofrece cuatro opciones seleccionables, una descripción y guarda `theme` en la tabla `meta` (y el antiguo `dark_theme`).
- Al arrancar, `ASTRONIUM_THEME=selva|amanecer|rio|noche` tiene prioridad para capturas; si no existe, se lee `theme` de la base; la migración acepta `dark_theme` o `ASTRONIUM_DARK=1` como Noche.
- Las pruebas `curated_themes_switch_and_are_stored_by_name` y `dark_palette_can_be_switched_at_runtime` comparten un mutex para no interferir con el estado global de egui.

## Verificación

- **Rust:** 39 pruebas superadas (core 12, escritorio 13, protocolo 6, almacén 8).
- **Android:** 42 pruebas superadas y 1 optativa omitida en la ejecución normal; con el anfitrión levantado pasan las 43. `StatsTest` 12, `BackupCryptoTest` 4, `SyncJournalTest` 7, `ReminderStoreTest` 4, `PhotoStoreTest` 2, `SyncTlsTest` 4, `ScreenshotSmokeTest` 9 y `LiveSyncTest` 1.
- **Emulador Android 17 / API 37:** se abrió Ajustes → Atmósfera, se tocó Amanecer, se detuvo por completo la app y se relanzó; la interfaz conservó Amanecer. Capturas en [`../design/review/android-0.1/20-ajustes-atmosferas-emulador.png`](../design/review/android-0.1/20-ajustes-atmosferas-emulador.png) y [`21-hoy-amanecer-emulador.png`](../design/review/android-0.1/21-hoy-amanecer-emulador.png).
- **Capturas Android:** [`17-hoy-amanecer.png`](../design/review/android-0.1/17-hoy-amanecer.png), [`18-diario-amanecer.png`](../design/review/android-0.1/18-diario-amanecer.png) y [`19-progreso-rio.png`](../design/review/android-0.1/19-progreso-rio.png).
- **Capturas de escritorio:** [`23-hoy-amanecer.png`](../design/review/desktop-0.1/23-hoy-amanecer.png), [`24-progreso-rio.png`](../design/review/desktop-0.1/24-progreso-rio.png) y [`25-dispositivos-atmosferas.png`](../design/review/desktop-0.1/25-dispositivos-atmosferas.png).

## Límites

- La atmósfera es una preferencia local: cada dispositivo elige la suya y no viaja por el registro de sincronización ni por las copias de seguridad.
- No hay selector de colores personalizados ni de contraste alto. Las ilustraciones del diario mantienen sus tonos originales como acento.
- El tema oscuro anterior se conserva como Noche; la documentación histórica de [`13-tema-oscuro.md`](13-tema-oscuro.md) describe la primera implementación.
