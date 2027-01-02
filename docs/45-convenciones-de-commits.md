# Cómo se escriben los commits

Este repositorio usa Conventional Commits con asunto en imperativo y un cuerpo que explica el motivo del cambio. El asunto no pasa de 72 caracteres; el cuerpo va separado por una línea en blanco y cuenta qué problema existía, qué se descartó y qué efecto tiene el cambio. No se escribe un cuerpo para repetir los nombres de los archivos del diff.

## Tipos que se usan aquí

- `feat`: una función visible para quien usa la app.
- `fix`: una corrección de comportamiento. El alcance va entre paréntesis (`fix(ui)`, `fix(build)`).
- `docs`: README, notas de arquitectura o acuerdos de trabajo.
- `build`: dependencias, empaquetado, perfiles de compilación o metadatos de los binarios.
- `test`: añadir o ajustar pruebas sin cambiar el comportamiento.
- `refactor` y `chore`: estructura interna o mantenimiento, sin mezclar una función nueva.

## Ejemplo

```text
fix(sync): conservar la nota al importar una copia antigua

La importación de un JSON sin metadatos borraba la hora y las etiquetas del
registro. Ahora esas claves ausentes se tratan como «conservar»; solo un null
explícito las limpia.
```

El asunto se entiende sin leer el diff, pero el cuerpo es el que justifica la decisión. Si un cambio rompe un formato guardado, se indica con `BREAKING CHANGE:` en el pie.

## Historial de esta entrega

La primera publicación de Astronium 1.0.0 se armó como un único commit inicial con el producto, los textos, los recursos y los binarios. El asunto es `feat: publicar Astronium 1.0.0 en Android y Windows`; el cuerpo explica por qué se añadieron el actualizador, el apoyo en Ajustes, la licencia, la autoría visible y la revisión de calidad. Las mejoras se terminaron antes de publicar la versión, así que no se inventa un historial de parches que no existió.

Cuando haya cambios posteriores, cada uno debe llevar su propio commit con el mismo formato. Si en el futuro se aplasta el historial o se importa una rama, conviene revisar que los asuntos nuevos mantengan el mismo criterio antes de etiquetar una release.

## Cambios de documentación posteriores

Los ajustes de texto también se pueden separar por motivo: por ejemplo, `docs: ordenar el README según los criterios vigentes` reorganiza la presentación y el `docs:` siguiente registra la decisión en esta guía. No se usa un mensaje genérico como «actualizar README» porque oculta qué se cambió y por qué.
