# Iconos y colores por hábito

**Estado:** al crear o editar un hábito se puede elegir su tono en ambos clientes; en Android también se elige el icono. La selección se guarda con el hábito y viaja por la sincronización.

## Android

- `AddHabitDialog` muestra una sección **Icono y color** debajo del tipo.
- Hay seis iconos ya disponibles (`book`, `drop`, `walk`, `moon`, `leaf`, `pen`) y seis tonos (`peach`, `sky`, `sage`, `gold`, `lilac`, `rose`).
- Cada modo propone un icono y un tono por defecto:
  - Sí/No: `leaf` + `sage`.
  - Cantidad: `drop` + `sky`.
  - Duración: `book` + `peach`.
  - Escala: `moon` + `lilac`.
- Cambiar de modo actualiza las propuestas mientras la persona no haya elegido manualmente un icono o un tono; si ya lo hizo, su elección se respeta.
- Al editar un hábito existente, el formulario parte de su icono y tono actuales.
- Las tarjetas de Hábitos y Hoy ya dibujan el icono y el fondo del tono elegidos. El valor se guarda en los campos `icon_key` y `color_key` que ya usaban el repositorio y el registro de operaciones.

## Escritorio

- El formulario **Nuevo hábito** y el de edición incluyen **Color del hábito**, con las mismas seis opciones y nombres en español.
- El tono por defecto sigue al tipo de hábito; al pulsar un tono se actualiza la vista previa de las chips y se guarda en `color_key`.
- La lista, el resumen y el registro usan ya ese tono. El escritorio sigue dibujando la inicial en lugar de un icono, por lo que no ofrece una elección de icono que no tendría efecto visual.
- `ASTRONIUM_OPEN_ADD_HABIT=1` abre la pantalla Hábitos con el formulario de alta al arrancar; sirve para capturar y revisar el formulario.

## Verificación

- Se amplió la prueba existente `ScreenshotSmokeTest.mainActionsWork` para abrir «Nuevo hábito», seleccionar `Icono moon`, `Color Lila`, comprobar que aparece «Icono y color» y cerrar. No se añadieron pruebas nuevas; la clase `ScreenshotSmokeTest` pasó en verde.
- Se revisó el formulario en el emulador Android 17 / API 37: el estado inicial en Sí/No muestra `leaf` + `sage`; al tocar la luna y el tono lila se marca esa pareja. Capturas: [`24-nuevo-habito-icono-color.png`](../design/review/android-0.1/24-nuevo-habito-icono-color.png) y [`25-nuevo-habito-eleccion.png`](../design/review/android-0.1/25-nuevo-habito-eleccion.png).
- El formulario de escritorio se revisó con una captura del ejecutable real: [`27-selector-color-habito.png`](../design/review/desktop-0.1/27-selector-color-habito.png).
- Los contadores no cambian: 42 pruebas Rust y 45 superadas + 1 omitida en Android; la sincronización de estos campos ya estaba cubierta por las pruebas de `habit.upsert`.

## Límites

- No hay selector libre de colores ni iconos personalizados: son las seis opciones curadas.
- El escritorio no muestra iconos de hábito, solo tonos; la elección de icono es una capacidad de Android.
- Cambiar el tono de un hábito no reescribe registros antiguos: el color es del hábito, no del registro.
