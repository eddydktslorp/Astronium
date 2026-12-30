# Límite de tres fotos por página

**Estado:** Android y escritorio admiten como máximo tres fotos distintas por página del diario.

El alcance de `docs/04-arquitectura-y-flujos.md` pide «hasta tres fotos opcionales» por página. El tope evita páginas interminables y mantiene ligera tanto la base local como la copia portable.

## Android

- `MAX_DIARY_PHOTOS = 3` en `data/AstroniumRepository.kt`.
- `setDiaryPhotos` limpia y deduplica la lista; si quedan más de tres lanza `IllegalArgumentException("Una página puede llevar hasta tres fotos.")` y no modifica la base ni el journal.
- `AppController.attachPhoto` comprueba el cupo antes de importar el archivo, de modo que una cuarta selección no deja un JPEG huérfano.
- `SyncJournal.applyDiary` recorta la lista remota a tres al aplicar `diary.set`: un registro antiguo o manipulado no puede saltarse el tope.
- La tarjeta Fotos deshabilita «Añadir foto» al llegar a tres y muestra «3 de 3 fotos»; para añadir otra hay que quitar una primero.

## Escritorio

- `MAX_DIARY_PHOTOS = 3` en `astronium-store`; `set_diary_photos` devuelve un error de sincronización si la lista supera el tope y `add_diary_photo` lo hereda.
- `apply_diary_set` recorta a tres las fotos que llegan por `diary.set`, igual que Android.
- `add_diary_photo_from_path` comprueba el cupo antes de importar el archivo y muestra «Una página puede llevar hasta tres fotos. Quita una para añadir otra.».
- Al llegar al máximo, la tarjeta cambia a «TRES FOTOS EN ESTA PÁGINA» y sustituye la ruta y el botón Añadir por el aviso de quitar una.
- Quitar fotos no cambia: sigue actualizando la lista y registrando `diary.set`.

## Verificación

- **Rust:** 40 pruebas superadas (core 12, escritorio 13, protocolo 6, almacén 9). `diary_photos_are_limited_to_three` comprueba que la cuarta falla sin alterar las tres guardadas ni la última operación.
- **Android:** 43 pruebas superadas y 1 optativa omitida (44 con anfitrión). `diaryPhotosAreLimitedToThree` en `SyncJournalTest` verifica el rechazo de la cuarta, el mensaje, que las tres primeras permanecen y que `diary.set` contiene exactamente tres `photo_ids`.
- `assembleDebug`, `cargo build --release -p astronium-desktop`, smoke de lanzamiento y `artifacts/SHA256SUMS.txt` se regeneran al cerrar la ronda.

## Límites

- El límite cuenta fotos distintas por página; la misma imagen seleccionada dos veces no ocupa dos lugares.
- Copias antiguas con más de tres fotos se importan recortadas a las tres primeras al pasar por el journal; no se borra el archivo JPEG original del equipo.
- No hay límite de tamaño por foto más allá de la compresión a 1600 px que ya aplica `photo_ops`/`PhotoStore`.
