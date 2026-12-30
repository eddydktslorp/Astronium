# Posponer recordatorios diez minutos

**Estado:** disponible en Android y en el aviso interno del escritorio. Es una acción local de cada dispositivo; no viaja por la sincronización ni modifica los hábitos.

## Comportamiento

- En la notificación de Android, igual para hábitos Sí/No y numéricos, aparece **Posponer 10 min**.
- En el aviso flotante del escritorio aparece el mismo botón, debajo de las acciones principales.
- Al pulsarlo se cierra el aviso actual y se vuelve a avisar diez minutos después.
- Si mientras tanto el hábito queda completado o archivado, el aviso pospuesto no aparece.
- En Android, borrar o reprogramar un recordatorio cancela también su aviso pospuesto. Un aviso pospuesto pendiente no sobrevive a un reinicio; las alarmas diarias sí se reprograman.
- En escritorio, la hora de posposición se guarda en `meta.desktop_reminders_snoozed`, de modo que sobrevive a cerrar y volver a abrir la aplicación.
- El globo de la bandeja de Windows no tiene botones: **Posponer 10 min** está en el aviso interno de Astronium.

## Implementación

### Android

- `ReminderScheduler.ACTION_SNOOZE` y `ReminderScheduler.snooze` en `data/Reminders.kt`.
- El receptor descarta la notificación y programa `AlarmManager.setAndAllowWhileIdle` con un `PendingIntent` único, usando el código de petición `500_000 + reminderId` para no sustituir la alarma diaria.
- La notificación añade una acción **Posponer 10 min** con código de petición `300_000 + reminderId`.
- La cantidad de minutos está en `ReminderScheduler.SNOOZE_MINUTES = 10`.

### Escritorio

- `REMINDER_SNOOZE_SECONDS` y `reminder_is_snoozed` en `main.rs`; el mapa `reminder_snoozed_until` se persiste en `meta.desktop_reminders_snoozed`.
- `check_desktop_reminders` omite el aviso mientras la posposición esté vigente. Al expirar se elimina la marca y, si el hábito sigue pendiente, vuelve a mostrar el aviso y la notificación de bandeja.
- Al pulsar **Posponer 10 min** en el aviso interno se guarda `ahora + 600 s`, se borra el registro de «ya avisado hoy» de ese recordatorio y se cierra el aviso.
- La lista de avisos pospuestos se limpia al borrar el recordatorio, al borrar su hábito y al restablecer la demostración.

## Verificación

- **Rust:** 37 pruebas superadas. `snoozed_reminder_waits_until_its_new_time` comprueba que la posposición sigue activa antes de su hora y se libera al llegar. Las pruebas existentes de serialización, hora y recorte UTF-16 siguen pasando.
- **Android:** 39 pruebas superadas y 1 optativa omitida. `ReminderStoreTest.reminderCanBeSnoozedForTenMinutes` comprueba que la notificación ofrece **Posponer 10 min**, que al pulsarla se descarta y que se añade una alarma única con retraso aproximado de diez minutos; cancelar el recordatorio retira las dos alarmas.
- Captura real del aviso de escritorio con el nuevo botón: [`22-recordatorio-posponer.png`](../design/review/desktop-0.1/22-recordatorio-posponer.png), tomada de la ventana en ejecución con un recordatorio vencido de «Beber agua». El modo `EFRAME_SCREENSHOT_TO` no siempre incluye el primer cuadro del `Area`, por lo que esta comprobación se hizo en vivo.

## Límites

- No hay posposición configurable (otros minutos) ni repetición indefinida sin interactuar con el aviso.
- La alarma pospuesta de Android es inexacta y puede retrasarse por Doze.
- En escritorio, los avisos solo se comprueban mientras la aplicación está abierta.
