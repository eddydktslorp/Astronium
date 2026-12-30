# Fuente de las maquetas

- `screens.html`: cinco pantallas (cuatro móviles y una de escritorio) con HTML y CSS. Se puede abrir directamente en un navegador moderno; las fuentes están en `fonts/`.
- `tablero.html`: lámina que reúne las cuatro pantallas móviles y la síntesis de paleta y tipografía. Usa las imágenes locales de `mockups/`.
- `fonts/`: Fraunces y Manrope, descargadas de Google Fonts bajo SIL Open Font License 1.1.
- `annotations.json`: notas de negocio por pantalla para Design Studio (cinco de `screens.html`, cuatro de `tablero.html`).
- `page-settings.json`: tipo `web`, tamaño de página y lienzo para Design Studio.

Las capturas PNG se generaron con Chromium y Playwright. No son una aplicación funcional: son una propuesta visual con datos de ejemplo.

Revisión de la ronda 16: `check_design` quedó sin problemas en 390×844 y 1440×1000 para `screens.html` y `tablero.html`. La escala tipográfica se normalizó a 12, 14, 19, 24, 40 y 67 px; las tarjetas usan `max-width:100%` y zoom proporcional en pantallas estrechas. Las pantallas de escritorio de `screens.html` se ocultan por debajo de 1100 px.
