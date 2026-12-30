# Diseño Studio

**StudioTheme** es el sistema visual de Astronium: «Diseño Studio» ordena la
tipografía (Fraunces para títulos y Manrope para interfaz), la paleta de bosque,
crema, oro y terracota, y los radios y espacios de las tarjetas.

- Referencia de tokens y señales de estilo: [`studio.css`](studio.css) (`--studio`, `.studio-ui`).
- Android: `StudioProvider` envuelve la interfaz y `AstroTheme.kt` define `StudioTheme`.
- Escritorio: `DesktopPalette` en `desktop/crates/astronium-desktop/src/main.rs` usa los mismos valores.
- La sección «Diseño Studio» aparece al final de Ajustes en la app.
