# Cierre de la ronda 40: verificación y pendientes

Fecha de cierre: 30 de diciembre de 2026.

## Verificación completa

- **Rust:** `cargo test --workspace` → 42 pruebas superadas (core 12,
  escritorio 13, protocolo 6, store 11), 0 fallos.
- **Android:** `./gradlew.bat --no-daemon testDebugUnitTest` → 46 pruebas,
  45 superadas, 1 omitida y 0 fallos.
- **APK:** `assembleDebug` correcto. SHA-256
  `42cf6ed653a8fae7660a2fd7ebe0a7197f99b014de20fda9df45851783469ccf`.
- **Escritorio:** el smoke del release con datos aislados salió con código 0;
  SHA-256 `0f1b938aaa2bd224c31926a54bf31313b5952f9ccebd854200f16acda41591e5`.

Al ejecutar por primera vez la suite completa en esta ronda falló
`ReminderStoreTest.reminderCanBeSnoozedForTenMinutes`: la alarma diaria se
programaba a las 09:00 y, al ejecutarse la prueba cerca de esa hora, el filtro
de alarmas encontraba primero la diaria y no la pospuesta. La prueba ahora elige
una hora dos horas posterior a la actual. Pasó focalizada y la suite completa
quedó en verde. No fue un fallo del producto.

## Comprobado en la entrega

- Hábitos Sí/No y numéricos con unidad, meta, dirección «al menos / como
  máximo», paso, icono, color, pausa, archivo y orden.
- Días fijos, cupo semanal de 1 a 7 días, historial de frecuencia y objetivo.
- Registro de hoy, deshacer, notas por registro y recuerdos del diario.
- Recordatorios múltiples, posposición, acciones de notificación en Android y
  omisión cuando el cupo semanal ya está cumplido.
- Diario con etiquetas, hasta tres fotos por página, búsqueda y resúmenes.
- Progreso con constancia, rachas, mapa de intensidad, patrones semanales,
  histogramas, series, dispersión y tendencias; descripciones accesibles en
  Android.
- Temas claros y oscuros y las cuatro atmósferas.
- Sincronización LAN HTTPS entre ambos clientes, trabajo offline, identidad
  estable, registro de operaciones y transferencia de fotos.
- Copias JSON, CSV y cifradas, retención configurable, importación total y
  respaldo automático en carpeta elegida.
- Acentos disponibles: no se añadieron servicios de nube, IA ni monetización.

## Pendientes conocidos del alcance 1.0

Al cierre de la ronda 40 no se habían implementado completos estos puntos de
`docs/04-arquitectura-y-flujos.md`:

- **Emparejamiento por QR:** la LAN se empareja con dirección y código de
  seguridad; no hay escaneo QR. **Resuelto después:** ver `docs/41-emparejamiento-qr.md`.
- **Etiquetas por registro de hábito:** las etiquetas existían solo en las
  páginas del diario. **Resuelto después:** ver `docs/38-registro-hora-etiquetas.md`.
- **Patrones por hora:** los registros no guardaban la hora. **Resuelto después:**
  ver `docs/39-patrones-por-hora.md`.
- **Ajuste «reducir movimiento»:** la interfaz no tenía un interruptor
  específico. **Resuelto después:** ver `docs/40-reducir-movimiento.md`.

Al cierre de la ronda 40 el objetivo general permanece activo y no se marca completo. Después se resolvió también el emparejamiento por QR; con ello no quedan pendientes conocidos del alcance 1.0 en este documento.
