# Días fijos de la semana

Cada hábito tiene ahora una programación semanal opcional. Un hábito nuevo se programa de lunes a domingo; al crear o editar se pueden marcar solo los días en que se practica.

## Interfaz

- **Android:** el diálogo Nuevo/Editar hábito muestra «Días de la semana» con siete chips (L, M, X, J, V, S, D). Todos empiezan marcados y no se permite dejar la fila entera sin selección.
- **Escritorio:** el formulario de hábito muestra la misma fila de siete casillas. Los hábitos ya existentes y los datos importados sin programación se tratan como diarios.

## Modelo y sincronización

`Habit.schedule_mask` es un entero entre 0 y 127. El bit 0 es lunes y el bit 6 domingo. El valor 0 significa todos los días; el valor 127 se normaliza a 0.

- SQLite de escritorio: columna `schedule_mask INTEGER NOT NULL DEFAULT 0`, con migración para bases antiguas.
- SQLite Android: columna `schedule_mask INTEGER NOT NULL DEFAULT 0`; versión 5 de la base, con migración v4→v5.
- El campo viaja en `habit.upsert` y en las copias JSON. La importación y la reconstrucción desde el registro lo conservan.
- Los CSV de hábitos de ambos clientes incluyen `schedule_mask`.
- Al cambiar solo la programación se emite un `habit.upsert`; si el valor normalizado no cambia, no se escribe ni se registra nada.

## Qué cambia en la app

- **Hoy** solo muestra los hábitos activos programados para la fecha actual. El total y el progreso del hero usan esa misma lista.
- **Progreso y sus cálculos** cuentan cada hábito solo en sus días programados: índice de constancia, porcentaje de cumplimiento, rachas, patrón semanal, histograma y lecturas locales. La línea histórica conserva ceros en los días no programados; el detalle por hábito se puede consultar en Hábitos.
- **Hábitos** sigue mostrando todos los activos, estén o no programados para hoy, para poder editarlos. La fila de días se edita desde el mismo formulario.
- **Recordatorios:** la alarma diaria se conserva, pero el receptor omite la notificación si el hábito está archivado, en pausa o no toca ese día. Escritorio hace la misma comprobación antes de avisar.
- **Notas de hoy y Deshacer** siguen disponibles para los registros del día; un registro hecho en un día no programado no se borra ni se oculta de las copias.

## Verificación

- Pruebas focalizadas de Rust y Android para rachas con un hábito de lunes/miércoles/viernes: los días no programados no rompen la racha.
- Pruebas focalizadas existentes de hábitos ampliadas para guardar, normalizar y reconstruir `schedule_mask` desde operaciones.
- Compilación de escritorio y de Android; la captura de escritorio del formulario está en [`design/review/desktop-0.1/29-dias-fijos-formulario.png`](../design/review/desktop-0.1/29-dias-fijos-formulario.png).

## Límites

No hay calendario completo ni excepciones por fecha: es una programación fija por día de la semana. Cambiar de programación no modifica registros antiguos.
