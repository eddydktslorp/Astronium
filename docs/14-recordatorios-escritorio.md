# Recordatorios en el escritorio

**Estado:** recordatorios locales diarios con aviso dentro de la aplicación y notificación nativa de Windows en la bandeja del sistema.

## Qué hace

- En **Hábitos**, cada tarjeta tiene un botón **Recordatorios** que abre un panel justo debajo de ese hábito.
- Se pueden añadir y quitar varios avisos diarios con hora y minuto (0–23 y 0–59), guardados como JSON en `meta.desktop_reminders` de la base SQLite local.
- Cuando llega la hora, si el hábito no está archivado ni completado ese día, aparece un aviso flotante en la esquina inferior derecha:
  - **Abrir y sumar** para hábitos numéricos (lleva a Hoy).
  - **Marcar hecho** para hábitos Sí/No.
  - **Posponer 10 min** para cualquier hábito. Cierra el aviso y lo vuelve a mostrar diez minutos después; el nuevo aviso no aparece si el hábito ya está hecho o archivado.
  - **Abrir** y **Cerrar**.
- En Windows aparece además una notificación de la bandeja del sistema con el nombre del hábito, la hora y el mismo recordatorio. El icono permanece en la bandeja mientras Astronium está abierta y se retira al cerrarla.
- La notificación del sistema no sustituye al aviso flotante: si Windows la rechaza o está en modo «No molestar», la persona sigue viendo el aviso dentro de la aplicación.
- Un recordatorio dispara como máximo una vez por día, salvo que se posponga: entonces se vuelve a mostrar diez minutos después. Si el hábito ya estaba completado o archivado, no se muestra. Añadir un recordatorio después de su hora no produce un aviso inmediato ese mismo día.
- Al eliminar un hábito se borran sus recordatorios. Al restablecer la demo se limpian todos.

## Implementación

- `DesktopReminder` y `ReminderAlert` viven en `main.rs`. La lista, el registro de avisos ya disparados y las horas de posposición se persisten en la tabla `meta` (`desktop_reminders`, `desktop_reminders_fired`, `desktop_reminders_snoozed`).
- `check_desktop_reminders` corre al abrir la app y luego cada 20 segundos; la interfaz solicita repintados mientras existan recordatorios.
- Los recordatorios se guardan por dispositivo y **no se sincronizan** con Android: cada cliente decide sus propios avisos.
- Los avisos se dibujan con `egui::Area` en primer plano, con una posición fija dentro de la ventana para que aparezcan incluso en el primer cuadro.
- `native_notifications.rs` envía la notificación del sistema con `Shell_NotifyIconW`: añade el icono de la app a la bandeja y luego lo modifica con `NIF_INFO`. No necesita identidad de paquete MSIX.
- Los modos de captura (`EFRAME_SCREENSHOT_TO`) y la variable `ASTRONIUM_DISABLE_NATIVE_NOTIFY=1` suprimen el icono para que las pruebas automáticas no dejen rastro en la bandeja.
- La preferencia de tema y los recordatorios sobreviven al cierre; los avisos pendientes de la sesión no.

## Notificación nativa de Windows

Se probó primero `notify-rust 4.19.1`, pero Windows rechazó el toast con `HRESULT 0x80073D54` («El proceso no tiene una identidad del paquete»), incluso tras registrar un AUMID de prueba en `HKCU\Software\Classes\AppUserModelId`. La dependencia se retiró.

La ruta que sí funciona para el ejecutable portable es el globo de bandeja de Win32: `native_notifications.rs` busca la ventana «Astronium», registra un icono con `LoadIconW`/`NIM_ADD` y muestra el texto con `NIM_MODIFY`+`NIF_INFO`; `NIIF_RESPECT_QUIET_TIME` deja que Windows respete «No molestar». El icono se elimina con `NIM_DELETE` al cerrar la app. Un proceso de **baja integridad** (por ejemplo, un sandbox que herede una etiqueta obligatoria baja) puede recibir `ERROR_ACCESS_DENIED` de la bandeja; en ese caso el aviso dentro de la ventana sigue funcionando. La copia normal del ejecutable se ejecuta con integridad media.

## Verificación

- **Rust:** 37 pruebas superadas. Incluyen serialización del recordatorio, hora programada, posposición, y dos pruebas del recorte UTF-16 usado en los búferes Win32.
- **Notificación nativa real:** con una copia del ejecutable fuera de la carpeta de trabajo (integridad media), un recordatorio vencido de «Beber agua» mostró `[recordatorio] bandeja del sistema: mostrada`; el mismo intento desde la carpeta con etiqueta baja devolvió «no disponible» y dejó el aviso en la app como respaldo.
- Captura del panel de recordatorios: [`16-panel-recordatorios-oscuro.png`](../design/review/desktop-0.1/16-panel-recordatorios-oscuro.png).
- Captura del aviso flotante con un recordatorio vencido: [`15-recordatorio-oscuro.png`](../design/review/desktop-0.1/15-recordatorio-oscuro.png).
- Captura del aviso flotante con **Posponer 10 min**: [`22-recordatorio-posponer.png`](../design/review/desktop-0.1/22-recordatorio-posponer.png).
- **Android:** 39 pruebas superadas y 1 optativa omitida.

## Límites

- Solo avisa mientras Astronium está abierta; al cerrarla no queda ningún proceso que dispare el recordatorio.
- La posposición está en el aviso interno de escritorio, no en el globo de bandeja de Windows. No hay repetición por días concretos.
- La notificación usa el icono genérico de Windows y su texto es fijo; pulsarla no abre Astronium. Las acciones «Marcar hecho» y «Abrir y sumar» están en el aviso flotante y en Android.
- El modo «No molestar», las notificaciones desactivadas o una política de escritorio pueden ocultar el globo; el aviso interno sigue disponible.
