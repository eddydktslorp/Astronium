# Primer corte Android · 0.1.0

**Fecha:** 30 de diciembre de 2026

> Actualización posterior: el corte local ya tiene UUID, journal de operaciones, cliente HTTP y diálogo Dispositivos. Ver [`07-sincronizacion-local.md`](07-sincronizacion-local.md).

## Qué se construyó

La primera porción vertical de Astronium ya funciona en Android. Utiliza el nombre, la paleta, las tipografías y los moldes de pantalla aprobados en el sistema visual. No es todavía la app todo en uno completa: es el núcleo local sobre el que se construirán el diario con fotos, la sincronización, los respaldos y las gráficas avanzadas.

### Recorridos verificados

- Abrir la app con datos de ejemplo.
- Ver Hoy y comprobar que el resumen (4 de 6) se recalcula.
- Sumar un vaso de agua y ver actualizado el subtítulo “7 de 8 vasos”.
- Marcar Caminar y comprobar que el control cambia a “como no hecho”.
- Abrir Hábitos, ver las tarjetas con su cumplimiento del mes en curso y abrir/cerrar el diálogo de nuevo hábito.
- Cambiar entre las cuatro pestañas y renderizar Progreso y Diario.

Estas acciones están cubiertas por `ScreenshotSmokeTest` y las reglas de cálculo por `StatsTest`.

## Decisiones de implementación

- **Kotlin + Compose + SQLite del sistema.** Sin frameworks de persistencia externos en este corte. La base tiene tablas para hábitos, registros diarios, diario y metadatos.
- **Dos modalidades de hábito.** `CHECK` (Sí/No) y tres modos numéricos (`QUANTITY`, `DURATION`, `SCALE`). El modo define el icono, la unidad sugerida y el paso rápido.
- **Dos tablas de la verdad.** Los registros son valores diarios; las rachas, porcentajes y constancia se calculan en `core/Stats.kt`.
- **Los datos de ejemplo solo existen cuando una prueba los pide.** `MainActivity` crea `AppController` con `seedDemo = false`; los builds de uso normal arrancan vacíos.
- **Estado Compose simple.** `AppController` envuelve al repositorio y publica un `AppState` inmutable. Las operaciones SQLite son pequeñas y síncronas en este corte; la frontera está preparada para pasar a ViewModel + IO cuando lleguen sincronización y más historial.
- **Diseño dibujado en Compose.** El arte vegetal, las barras semanales, las líneas, el mapa de calor y los anillos son Canvas nativos; no hay imágenes raster pesadas.

## Capturas de la app real

Las capturas se generan con Robolectric Native Graphics y se guardan en [`../design/review/android-0.1/`](../design/review/android-0.1/).

- `01-hoy.png`
- `02-progreso.png`
- `03-diario.png`
- `04-habitos.png`

## Riesgos y deuda consciente

- El texto de la primera versión está incrustado en Kotlin; la extracción a recursos para traducciones queda pendiente.
- No hay migraciones de base de datos todavía: la versión 1 es el primer esquema.
- Los hábitos no se pueden editar ni archivar desde la interfaz. El repositorio ya guarda el campo `archived` y el orden, pero faltan las acciones.
- El diario aún no guarda fotos; la ilustración actual es decorativa local.
- La sincronización LAN y el respaldo son la siguiente porción de mayor riesgo; no deben declararse disponibles hasta tener pruebas de conflictos y restauración.
- El signo de porcentaje y las cifras finas usan Fraunces; conviene revisar legibilidad en pantallas pequeñas en dispositivos reales.

## Siguiente porción recomendada

1. Completar la gestión de hábitos (editar, archivar, borrar).
2. Diario con fotos y búsqueda.
3. Exportación JSON/CSV y respaldo automático en carpeta.
4. Sincronización LAN entre el portátil Rust y Android.
5. Notificaciones y recordatorios.

La prioridad 1 y 2 mantienen la app útil sin servidores; la 3 y la 4 son el diferencial local-first.
