# Búsqueda en el diario

**Estado:** implementada en escritorio y Android, sobre los datos locales de SQLite.

## Qué hace

- Busca sin distinguir mayúsculas en el **texto** de las páginas y en sus **etiquetas**.
- No requiere conexión: la búsqueda se hace en el dispositivo.
- En Android, la lupa del encabezado del Diario abre un diálogo con el campo de búsqueda, el número de coincidencias y una lista de páginas con fecha, fragmento del texto y etiquetas. Al tocar una coincidencia se abre esa página.
- En escritorio, el campo **Buscar** aparece debajo del encabezado del Diario. Mientras hay texto, la columna derecha muestra los resultados; al tocar una fila se abre esa fecha. Al vaciar el campo vuelve la lista de días anteriores.
- Si se busca una palabra con `#`, el carácter se ignora para buscar en etiquetas y texto.

La búsqueda devuelve como máximo 40 páginas en Android y muestra las 6 más recientes en escritorio. No es todavía una búsqueda difusa ni por fotos: el diario aún no tiene fotos.

## Prueba real

En el emulador Android 17 / API 37 se abrió Diario → lupa → se escribió `calma` y la app mostró **2 páginas encontradas** con los fragmentos y las etiquetas correspondientes (`#calma #caminar #familia` y `#calma #domingo`).

Captura: [`08-busqueda-emulador.png`](../design/review/android-0.1/08-busqueda-emulador.png).

## Siguientes pasos

- Búsqueda por fechas/rango y por hábitos si el diario crece.
- Búsqueda sobre texto de fotos solo si en el futuro se añade OCR local opcional; no está en el alcance actual.
- El siguiente bloque pendiente relacionado es guardar fotos en el diario y llevarlas a la sincronización y a las copias.
