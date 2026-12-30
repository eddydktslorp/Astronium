# Fotos en el diario

**Estado:** primera versión funcional, local y sincronizada entre Android y escritorio.

## Qué hace

- Cada página del diario puede tener hasta tres fotos, guardadas como archivos JPEG locales direccionados por su SHA-256. El tope se aplica en ambos clientes y en el journal; detalle en [22-limite-fotos.md](22-limite-fotos.md).
- Antes de guardar, las imágenes se reducen a un máximo de 1600 px de lado, se corrige su orientación EXIF y se recomprimen como JPEG calidad 82. Este proceso se hace en el dispositivo.
- Android usa el selector de fotos del sistema (`GetContent`) y una tarjeta **Fotos** dentro de la página del diario.
- El escritorio muestra las fotos en la página y permite añadir una desde una ruta JPG/PNG del equipo.
- Cada foto puede quitarse de la página con **Quitar** (Android y escritorio); el archivo local queda huérfano hasta la siguiente limpieza de copia.
- La lista de hashes `photo_ids` forma parte de `diary.set`; el registro de operaciones sigue siendo el mismo.

## Transporte de fotos

Las fotos no se envían dentro del JSON de operaciones. El anfitrión Rust expone:

- `POST /api/photo/{sha256}` para subir el JPEG crudo (valida SHA-256).
- `GET /api/photo/{sha256}` para descargarlo.

Android sube las fotos locales antes de pedir la ronda de sincronización. Después de reconstruir su estado, descarga del anfitrión las que falten en `filesDir/photos`. El anfitrión las guarda en `photos/` junto a `astronium.db`. Las fotos usan el mismo token de emparejamiento y la misma red local que la sincronización.

## Archivos y copias

El JSON de copia incluye los `photo_ids` de cada página y, en el arreglo opcional `photos`, los JPEG locales disponibles en base64 con su hash SHA-256. Al importar se valida cada hash antes de tocar la base y se restauran los bytes; una copia antigua sin `photos` sigue siendo válida. Las copias CSV no incrustan imágenes. Ver [`08-copias-de-seguridad.md`](08-copias-de-seguridad.md).

## Verificación real

- **Rust:** 24 pruebas superadas. Se cubren normalización, hash estable, guardado, rechazo de hash incorrecto, orientación EXIF girada (40×20 → 20×40) y copia JSON con foto restaurada.
- **Android:** 23 pruebas superadas y 1 optativa omitida. Se cubren orientación EXIF, guardado y la copia con foto restaurada.
- **Emulador Android 17 / API 37 con anfitrión Rust real:**
  1. Se eligió una imagen con el selector de fotos y apareció en la tarjeta Fotos del diario (ver [`09-foto-emulador.png`](../design/review/android-0.1/09-foto-emulador.png)).
  2. La sincronización subió la foto y `diary.set` al anfitrión: 639 operaciones, `photo_ids` correcto en la base del escritorio y archivo JPEG en `photos/`.
  3. El escritorio cargó la foto desde su carpeta local y la mostró en el diario (ver [`09-diary-photo.png`](../design/review/desktop-0.1/09-diary-photo.png)).
  4. Se borró el JPEG local de Android y se sincronizó de nuevo: Android lo descargó del anfitrión y lo volvió a mostrar.
- La imagen de prueba usada está en [`foto-prueba-diario.jpg`](../design/review/android-0.1/foto-prueba-diario.jpg).

## Límites conocidos

- La foto eliminada deja su archivo local hasta que la importación de una copia limpia los no referenciados; no hay recolector de basura continuo.
- Las copias CSV no incluyen los bytes; ver arriba.
- En cada sincronización Android vuelve a subir todas las fotos locales (no hay un protocolo de «ya existe»); para un diario personal pequeño es suficiente por ahora.
- La búsqueda del diario no busca dentro de imágenes ni metadatos EXIF.
