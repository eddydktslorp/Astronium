# Primer corte de escritorio · Rust + egui

**Fecha:** 30 de diciembre de 2026

> Actualización posterior: este documento describe el corte local inicial. La sincronización LAN ya está implementada y verificada; ver [`07-sincronizacion-local.md`](07-sincronizacion-local.md). Las capturas de Dispositivos en `design/review/desktop-0.1/05-devices.png` son de la versión con anfitrión activo.

## Qué se construyó

El cliente de escritorio de Astronium ya compila como ejecutable nativo y se ejecuta en Windows. Reproduce la misma porción vertical local que Android (Hoy, Hábitos, Progreso, Diario y el estado de Dispositivos) con SQLite y una interfaz propia en egui.

La app se verificó generando capturas desde su propio bucle de render con el modo `EFRAME_SCREENSHOT_TO`. No se usó el árbol de accesibilidad ni automatización de escritorio: la aprobación de Computer Use para este ejecutable no llegó a concederse, así que la verificación visual se hizo dentro de la propia app.

Capturas en [`design/review/desktop-0.1/`](../design/review/desktop-0.1/):

- `01-today.png`
- `02-progress.png`
- `03-diary.png`
- `04-habits.png`
- `05-devices.png`

## Organización

- `astronium-core`: modelos `Habit`, `EntryMode`, `DiaryEntry`, `AppState`, funciones de fechas y estadísticas; 7 pruebas.
- `astronium-store`: `Repository` sobre rusqlite/SQLite embebido, con el mismo esquema de tablas que Android; 2 pruebas.
- `astronium-desktop`: app eframe, tipografías Fraunces y Manrope empaquetadas, arte y gráficas dibujadas con el painter de egui.

Se usa el toolchain GNU de Rust en este equipo. El toolchain MSVC falló al compilar `sqlite3.c` con `cl.exe` (error D8050); el build GNU, con los archivos temporales redirigidos a `target/`, funciona y pasó todas las pruebas.

## Qué se puede hacer

- Ver y actualizar Hoy: marcar Sí/No, sumar dosis numéricas y ver el resumen del día.
- Crear un hábito Sí/No, cantidad, duración o escala con meta opcional.
- Cambiar el periodo de Progreso entre 7, 30 y 90 días.
- Consultar estadísticas, mapa de calor y sparklines reales.
- Seleccionar un día en Diario, editar texto y etiquetas, y guardar; o abrir una página en blanco.
- Ver el estado pendiente de Dispositivos y restablecer los datos de ejemplo en debug.

## Decisiones y límites

- La UI usa pintura absoluta para las piezas visuales (portada, barras, línea, mapa de calor, ilustración) y widgets egui para texto y formularios.
- La estética general coincide con el sistema aprobado: bosque profundo, crema, oro semilla, tarjetas redondeadas, Fraunces + Manrope.
- La fecha y el saludo son los del sistema.
- La app de escritorio no sabe todavía nada de Android; la sincronización es la siguiente porción de riesgo.
- El identificador SQLite actual es entero. El contrato de sincronización ya usa ids de texto estables; antes de conectar los clientes hay que añadir UUID y registro de operaciones en ambas bases.
- El ejecutable de depuración es grande (~313 MB). Un build release está pendiente de recorte y empaquetado.
