# Recordatorios y cupo semanal

Los hábitos con un cupo de **N días por semana** podían seguir avisando un día más
aunque el cupo ya estuviera cumplido. Desde esta versión, ambos clientes
comprueban el avance de la semana antes de mostrar el recordatorio.

## Comportamiento

- La semana sigue siendo de **lunes a domingo**. Un día cuenta cuando el hábito
  cumple su meta diaria (la meta numérica y su dirección incluidas).
- `weeklyQuotaMet` / `weekly_quota_met` es verdadero cuando el hábito tiene cupo
  semanal y los días cumplidos ya alcanzan ese cupo.
- Android: el receptor de la alarma deja de notificar y cancela la notificación
  anterior de ese recordatorio. Las acciones «Marcar hecho», «Sumar paso» y
  «Posponer 10 min» conservan su funcionamiento.
- Escritorio: `check_desktop_reminders` omite el aviso y el aviso flotante y
  marca el recordatorio como atendido para ese día, igual que cuando un hábito
  ya se había completado.
- Los hábitos de días fijos, pausados o archivados conservan la misma lógica
  anterior.
- La comprobación se hace al llegar la hora programada. Si se cumple el cupo
  después, el aviso ya mostrado no desaparece por sí solo en escritorio.

## Verificación

Se ampliaron pruebas existentes, sin añadir suites:

- `astronium-core::tests::best_streak_finds_longest_run`: con dos días
  completados, el cupo de 2 está cumplido y el de 3 todavía no.
- `StatsTest.bestStreakFindsLongestRun`: el mismo caso en Android.
- Compilación focalizada Android (`StatsTest`): correcta.

No hay cambios de esquema, de sincronización ni de copias: el cupo semanal ya
viajaba en `habit.upsert` y en el historial.
