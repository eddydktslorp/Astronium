# Reducir movimiento

La interfaz de Astronium incluye un ajuste local para reducir el movimiento de la interfaz. No cambia el contenido ni los datos: solo evita transiciones y destellos visuales.

## Interfaz

- **Escritorio:** Dispositivos → Apariencia → **Movimiento**. Se elige «Normal» o «Reducir movimiento». El ajuste se guarda en la base local y se aplica de inmediato a los estilos de egui (`animation_time = 0`), por lo que los cambios de pantalla y los controles dejan de animarse. La opción se conserva al cerrar y volver a abrir la app.
- **Android:** Ajustes → **Movimiento**. Se elige «Normal» o «Reducir movimiento». Se guarda en `SharedPreferences` con la preferencia local `reduce_motion`. Al activarlo se sustituye el `RippleConfiguration` de Material 3 por uno transparente, de modo que las pulsaciones no producen el destello de ripple. La preferencia sobrevive al cierre de la actividad.

El ajuste no modifica las animaciones del sistema operativo.

## Implementación

- Escritorio (`desktop/crates/astronium-desktop/src/main.rs`): `DESKTOP_REDUCE_MOTION` es un `AtomicBool` leído por `apply_desktop_visuals`; el valor inicial se toma de la meta `reduce_motion` y el control aparece en la tarjeta de Apariencia de Dispositivos. Para las capturas de QA se añadió `ASTRONIUM_DEVICES_SCROLL`, que desplaza la pantalla de Dispositivos; `ASTRONIUM_REDUCE_MOTION=1` permite arrancar con el ajuste activo.
- Android (`AppController.kt`, `MainActivity.kt`, `ui/components/AstroDialogs.kt`, `ui/AstroniumApp.kt`): el controlador expone `reduceMotion` y `changeReduceMotion(Boolean)`. `MainActivity` envuelve el contenido con `CompositionLocalProvider(LocalRippleConfiguration provides ...)` cuando se pide movimiento reducido. La app Compose no tenía animaciones propias; las transiciones de pantalla las aporta el sistema, por eso el ajuste se limita a desactivar el ripple.

## Verificación

- Rust: `cargo +stable-x86_64-pc-windows-gnu test -p astronium-desktop dark_palette_can_be_switched_at_runtime` (prueba existente ampliada): pulsa el ajuste, comprueba `animation_time == 0.0` en `ctx.style_of(egui::Theme::Light)` y el retorno a un valor positivo en modo normal.
- Android: `./gradlew.bat --no-daemon testDebugUnitTest --tests 'app.astronium.mobile.ui.ScreenshotSmokeTest.settingsDialogSelectsCuratedTheme'` (prueba existente ampliada): pulsa «Reducir movimiento», comprueba el estado del controlador, pulsa «Normal» y comprueba que se apaga. `compileDebugKotlin` también terminó correctamente.
- Captura de escritorio: `design/review/desktop-0.1/33-reducir-movimiento.png`, generada con `ASTRONIUM_START_SCREEN=devices`, `ASTRONIUM_DEVICES_SCROLL=620` y `ASTRONIUM_REDUCE_MOTION=1` sobre una base aislada.

No se añadieron pruebas nuevas: se ampliaron la prueba de cambio de atmósfera de escritorio y la prueba de ajustes existente de Android.

## Límites

- En Android el ajuste cubre el ripple de Material; no controla animaciones globales del sistema (ventanas, teclado o notificaciones).
- En escritorio `animation_time` afecta a las animaciones de egui; el dibujo de las gráficas y el estado de la app no cambian.
