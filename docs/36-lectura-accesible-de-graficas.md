# Lectura accesible de las gráficas

Las gráficas de Progreso se dibujan con `Canvas` de Compose o con celdas sin
texto. Un lector de pantalla podía leer los títulos, pero no la información
principal de esas visualizaciones. Esta ronda añade descripciones semánticas en
Android sin cambiar el aspecto de la interfaz.

## Qué anuncia cada gráfica

- **Tendencia de constancia:** número de días, valor mínimo, máximo y último.
- **Mini tendencias por hábito:** mínimo, máximo y último porcentaje de los
  últimos días.
- **Dispersión de registros numéricos:** cantidad de puntos, valor máximo y
  objetivo, cuando existe.
- **Mapa de constancia:** cada celda con fecha anuncia su porcentaje de
  cumplimiento; las celdas sin fecha no se anuncian.
- Las gráficas sin datos suficientes tienen un texto alternativo explícito.

Las etiquetas de los ejes, los porcentajes visibles y los textos explicativos
de cada tarjeta se mantienen. No se añadieron permisos, dependencias ni cambios
de datos, sincronización o copias. El escritorio conserva sus resúmenes
numéricos visibles junto a cada gráfica.

## Verificación

Se amplió la prueba de humo existente `rendersTheFirstLocalSlice`: comprueba que
la celda de hoy del mapa de constancia expone la fecha y el porcentaje
esperados. La prueba focalizada pasó.
