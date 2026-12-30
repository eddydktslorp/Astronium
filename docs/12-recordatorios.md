# Recordatorios de hábitos

**Estado:** recordatorios locales diarios implementados en Android y en escritorio. Android usa notificaciones del sistema; el escritorio muestra un aviso dentro de la app y una notificación nativa de Windows en la bandeja (ver [`14-recordatorios-escritorio.md`](14-recordatorios-escritorio.md)).

## Android

Cada hábito puede tener **varios recordatorios diarios**. Se gestionan desde:

**Hábitos → Editar o archivar → Recordatorios diarios**.

- La hora y los minutos se eligen en el diálogo y se pueden añadir o quitar varios recordatorios por hábito.
- Los recordatorios se guardan en preferencias locales del teléfono (no forman parte de los datos sincronizados; cada dispositivo decide sus avisos).
- Se piden los permisos de notificación en Android 13+ desde el propio diálogo. Si las notificaciones están desactivadas en el sistema, se ofrece abrir sus ajustes.
- Al dispararse un aviso, si el hábito ya está marcado ese día o está archivado, no se muestra.
- Los hábitos Sí/No incluyen una acción **Marcar hecho** en la notificación; al pulsarla se registra el hábito y se descarta el aviso. En hábitos numéricos la notificación abre la app.
- Todas las notificaciones incluyen **Posponer 10 min**. Al pulsarla se descarta el aviso y se programa una alarma única para diez minutos después; si el hábito ya está hecho, ese aviso pospuesto no aparece.
- Las alarmas diarias se reprograman al reiniciar el dispositivo o al actualizar el APK.

## Implementación

- `ReminderStore` guarda `id`, `habitId`, `hour` y `minute` en `astronium_reminders`.
- `ReminderScheduler` usa `AlarmManager.setInexactRepeating` con `RTC_WAKEUP` y un `PendingIntent` explícito; no usa cronómetros ni servicios en segundo plano.
- La acción **Posponer 10 min** envía `ACTION_SNOOZE` al receptor y programa un `AlarmManager.setAndAllowWhileIdle` único con un `PendingIntent` de código de petición distinto (offset `500_000`), para no sobrescribir la alarma diaria. Al reprogramar o borrar un recordatorio se cancelan ambas alarmas.
- `ReminderReceiver` valida permisos, comprueba el estado actual del hábito y construye la notificación en el canal `astronium_recordatorios`.
- `ReminderBootReceiver` reacciona a `BOOT_COMPLETED` y `MY_PACKAGE_REPLACED`.
- Al eliminar un hábito se cancelan y quitan sus recordatorios; al restablecer la demostración se limpian todos.

## Verificación

- **Robolectric `ReminderStoreTest`** (4 pruebas): alta/lista/borrado y formato de horas; alta y cancelación de la alarma diaria; disparo del receptor crea una notificación y la acción **Marcar hecho** la descarta y marca el hábito como completado ese día; **Posponer 10 min** figura en la notificación, la descarta y crea una alarma única unos diez minutos después.
- **Android:** 39 pruebas superadas y 1 optativa omitida.
- **Rust:** 37 pruebas superadas, incluidas las pruebas de serialización, hora programada y posposición del recordatorio de escritorio.

No se pudo repetir la prueba visual en el emulador en esta ronda por inestabilidad del entorno de emulación; la lógica de alarma y notificación sí pasó en Robolectric.

## Límites

- En escritorio los recordatorios solo avisan mientras la app está abierta; las notificaciones del sistema usan el globo de bandeja de Windows.
- Sí hay botón de posponer 10 minutos; sigue sin haber avisos para hábitos numéricos que hagan directamente la suma desde la notificación.
- Un aviso pospuesto pendiente no sobrevive a un reinicio del dispositivo; la alarma diaria sí se reprograma.
- El horario es local y de repetición diaria; no hay recordatorios por días concretos ni por frecuencia semanal.
- El sistema puede retrasar las alarmas inexactas durante Doze.
