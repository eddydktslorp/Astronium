# Sumar un paso desde el recordatorio de Android

**Estado:** las notificaciones de recordatorio de hábitos numéricos ya ofrecen una acción directa para sumar su paso diario.

Hasta ahora un recordatorio de hábito numérico solo se podía posponer o abrir la app. Ahora la notificación incluye **«Sumar \<paso\> \<unidad\>»** (por ejemplo «Sumar 1 vasos» o «Sumar 5 min»), además de **Posponer 10 min**.

- La acción llama a `AstroniumRepository.addStep(habit, today)` con el hábito y la fecha del momento de pulsar la notificación. El registro queda como `log.add`, igual que un toque en la tarjeta de Hoy.
- Se ignora si el hábito ya está archivado o en pausa.
- La notificación se cancela tras sumar. El posponer sigue funcionando como antes.
- Los hábitos Sí/No conservan **Marcar hecho**; si el hábito es numérico se muestra en su lugar la acción de sumar.
- El recordatorio de escritorio ya permitía abrir la app y sumar; no cambia.

## Verificación

- Se ejecutó la clase existente `ReminderStoreTest` en Android y pasó; no se añadió una prueba nueva. La acción reutiliza `AstroniumRepository.addStep`, que ya emite `log.add` y participa en el journal.
- El cambio se compiló con `compileDebugKotlin` durante la ejecución de la prueba.

## Límites

- La acción suma exactamente un paso del hábito; no abre un teclado para escribir otra cantidad.
- El texto usa la unidad guardada del hábito en plural; no se ajusta el plural de forma automática.
