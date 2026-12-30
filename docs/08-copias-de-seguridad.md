# Copias de seguridad, exportación e importación

**Estado:** primera versión funcional en escritorio y Android.

## Formato portable

Una copia JSON de Astronium contiene:

- `format: "astronium-backup"` y `version: 1`.
- `exported_at`.
- `habits`: UUID, nombre, modo (`CHECK`, `QUANTITY`, `DURATION`, `SCALE`), unidad, meta, paso, icono, color, posición y archivado.
- `logs`: `habit_id` (UUID), fecha y valor diario.
- `diary`: fecha, texto, etiquetas y `photo_ids`.
- `photos` (opcional): JPEG en base64 para las fotos locales referenciadas por el diario, con `hash`, `mime` y `data`.

El contrato está en [`protocol/v1/backup.schema.json`](../protocol/v1/backup.schema.json). Los CSV exportan las mismas entidades en tres tablas: `habitos`, `registros` y `diario`. Las celdas con comas, comillas o saltos de línea se escapan.

El JSON **no incluye** el token de emparejamiento ni el registro de operaciones. Las fotos locales disponibles viajan dentro de `photos`: cada objeto lleva el JPEG normalizado, su MIME y el SHA-256 que se comprueba al importar. Si una foto sólo tenía `photo_ids` (por ejemplo, una copia antigua o un archivo que faltaba), la copia sigue siendo válida y la página puede mostrar «Foto no disponible» hasta que llegue por sincronización. Los CSV no incrustan bytes de fotos.

## Escritorio Rust

La sección **Dispositivos → Respaldos y copias** permite:

- Elegir una carpeta de copias (por defecto `Documentos\Copias de Astronium`).
- Activar la copia automática mientras la app esté abierta.
- Elegir frecuencia entre 6 horas, un día o una semana.
- Conservar las últimas 5, 10 o 20 copias.
- **Copiar ahora**: escribe `astronium-backup-AAAAMMDD-HHMMSS-mmm.json` de forma atómica.
- **Exportar CSV**: escribe `astronium-habitos-…csv`, `astronium-registros-…csv` y `astronium-diario-…csv`.
- **Revisar copia**: lee y valida un JSON y muestra un resumen antes de reemplazar nada.
- **Exportar copia cifrada**: con una contraseña escrita en el campo opcional, guarda un sobre `astronium-encrypted-backup` en `astronium-backup-…-cifrada.json`. La contraseña no se persiste.

La importación confirmada reemplaza hábitos, registros y diario locales; conserva la identidad y el emparejamiento del anfitrión y reinicia el registro de sincronización con una línea base del estado importado. Antes de reemplazar datos se validan y guardan las fotos incluidas; después se retiran los archivos de foto que ya no referencia ninguna página importada. Los Android vinculados reciben el nuevo estado al sincronizar. La retención sólo borra archivos con el prefijo `astronium-backup-` y extensión `.json`; no toca otros archivos de la carpeta elegida.

La frecuencia se comprueba al arrancar y cada 30 segundos mientras la app está abierta. No hay proceso en segundo plano: si Astronium está cerrada, no se crean copias.

## Android

**Ajustes → Copias de seguridad** ofrece:

- **Exportar copia JSON completa** mediante el selector de documentos de Android.
- **Exportar copia cifrada** con una contraseña de al menos 8 caracteres; el archivo se llama `astronium-backup-…-cifrada.json` y no se puede abrir sin ella.
- **Exportar las tres tablas CSV (ZIP)**; dentro del ZIP están `astronium-habitos.csv`, `astronium-registros.csv` y `astronium-diario.csv`.
- **Elegir archivo de copia** y ver una vista previa con hábitos, registros, páginas y fecha de exportación antes de confirmar.
- Para abrir una copia cifrada, escribe primero su contraseña en el mismo campo y elige el archivo; si falta, Astronium pide la contraseña.
- **Copia automática**: elegir una carpeta con el selector de árbol de Android, activar el interruptor y escoger 6 h, 24 h o una semana. Se conservan 5, 10 o 20 copias JSON.
- **Copiar ahora**: crea una instantánea manual en la carpeta elegida.

Android guarda el permiso de la carpeta con `takePersistableUriPermission`. Los archivos se crean con `DocumentFile` y el formato de nombre `astronium-backup-AAAAMMDD-HHMMSS.json`. Las copias automáticas se comprueban al iniciar y después de cada cambio local; igual que en escritorio, requieren que la app esté abierta.

La importación confirmada reemplaza los datos locales de ese Android y regenera la outbox con una línea base. Si el teléfono sigue vinculado, la siguiente sincronización enviará ese estado al portátil; si ya existían otros datos en el anfitrión, se fusionarán según el orden del registro, no se borrarán los que no estén en la copia.

## Verificación

- **Rust:** 32 pruebas superadas. Incluyen ida y vuelta de la copia JSON con una foto, restauración de datos y bytes, validación de un base64 alterado, reconstrucción del journal, CSV con escapes, escritura de instantánea y lectura validada, y el sobre cifrado (ida y vuelta, contraseña incorrecta, datos alterados y contraseña demasiado corta).
- **Escritorio:** con la copia automática activada en una base aislada, el arranque creó `astronium-backup-20261230-020133-188.json` (38.535 bytes) en la carpeta configurada y actualizó `last_backup_at`. La carpeta por defecto es `Documentos\Copias de Astronium`, fuera de la carpeta del código.
- **Android:** 31 pruebas superadas y 1 optativa omitida. `SyncJournalTest` incluye ida y vuelta por JSON, importación que restaura datos y fotos, rechazo de una foto corrupta y un ZIP con los tres CSV. `BackupCryptoTest` comprueba el cifrado y descifra un vector generado por Rust.
- **Cifrado de copias:** se documenta en [`16-cifrado-de-copias.md`](16-cifrado-de-copias.md); el sobre y su ejemplo están en [`protocol/v1/encrypted-backup.schema.json`](../protocol/v1/encrypted-backup.schema.json) y [`protocol/v1/encrypted-backup.example.json`](../protocol/v1/encrypted-backup.example.json).
- **Emulador real Android 17 / API 37:** se exportó un JSON de 43,125 bytes con 6 hábitos, 348 registros y 4 páginas; se descargó y validó contra el esquema JSON Schema 2020-12 de la copia. Se abrió una copia desde el selector y se mostró la vista previa `6 hábitos · 348 registros · 4 páginas de diario` antes de confirmar.
- **Copia con foto:** se generó con el código Rust actual una copia de ejemplo de 163.265 bytes (6 hábitos, 303 registros, 4 páginas y 1 foto incrustada de 133.684 caracteres base64 en `photos`). El validador `jsonschema` Draft 2020-12 la aceptó y el `photo_ids` de la página coincide con el hash de la foto. El ejecutable release arrancó y salió con código 0 en modo de captura.
- Se eligió la carpeta `Documents` en el selector de árbol y se activó la copia automática. Android escribió `astronium-backup-20261230-015926.json` y mostró «Copia automática guardada» y «Última copia: 30/12 · 01:59».
- Captura real del diálogo: [`05-copias-emulador.png`](../design/review/android-0.1/05-copias-emulador.png). Ejemplo exportado por la app: [`backup-ejemplo-android.json`](../design/review/android-0.1/backup-ejemplo-android.json).

## Límites y siguientes pasos

- Las **copias automáticas siguen siendo JSON legibles**; el cifrado con contraseña se aplica sólo a la exportación cifrada manual. La sincronización LAN usa HTTPS con certificado propio y código de seguridad TLS.
- Las copias CSV no contienen los bytes de las fotos; para una restauración completa usa la copia JSON.
- Las copias automáticas no corren con la app cerrada (no hay WorkManager).
- El selector de árbol de Android 17 no permite usar la raíz de `Download`; hay que elegir otra carpeta, como `Documents` o una subcarpeta permitida.
- La importación en un Android vinculado se fusiona con el estado del anfitrión; no hay todavía una orden «restaurar y reemplazar en todos los dispositivos».
