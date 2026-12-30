# Astronium · sistema visual

**Propuesta 01 · 30 de diciembre de 2026**

## 1. Concepto

> **Hábitos y diario local para Android y Windows.**

Astronium nace de un árbol amazónico. La interfaz traduce esa idea en un objeto cotidiano: un cuaderno de campo que se abre al amanecer o al anochecer, con páginas cálidas, tinta verde profunda, semillas doradas y pequeños gestos de luz.

No es una app de sueño, pero toma prestada su cualidad atmosférica: fondos con profundidad, ritmo lento, tarjetas que se pueden tocar, una sensación de refugio. No es minimalista en el sentido de vacía, ni maximalista en el sentido de ruidosa. **Cada pantalla tiene un gesto protagonista y el resto lo acompaña.**

Palabras guía: `botánico`, `nocturno`, `táctil`, `editorial`, `local`, `con raíz`.

### Lo que se toma de la investigación visual

- De las apps de sueño y calma: atmósfera, degradados profundos, paisajes sugeridos, una cifra grande y serena.
- De las apps de bienestar todo en uno: varios dominios conviviendo sin que la persona se pierda; cada dominio tiene un resumen y una puerta al detalle.
- De Loop: disciplina del modelo, foco y respeto por el dato que ya existía.
- De I Am Sober: un tono sin juicio; el progreso no se presenta como castigo.

No se copian pantallas, mascotas, ilustraciones ni activos de ninguna app. Las referencias están en [`referencias.md`](referencias.md).

## 2. Marca

- **Wordmark:** `astronium` en Fraunces itálica, minúsculas, con un punto de calidez. En escritorio se muestra solo el wordmark.
- **Símbolo:** una semilla-estrella de cuatro puntas que nace entre dos hojas. Resume árbol, estrella, día y noche. Se usa solo o acompañado del wordmark; nunca dentro de un círculo genérico de interfaz.
- **Ilustración:** ramas y hojas abstractas, recortes suaves, semillas luminosas, colinas y atardeceres. Trazos generosos, sin caricatura ni emojis.
- **Fotografía:** el diario puede incluir fotos propias; la app no impone un banco de imágenes ni una mascota.

## 3. Color

Los tokens completos están en [`tokens.json`](tokens.json). La pareja base:

| Rol | Día | Noche |
|---|---|---|
| Fondo | `#F5EFE4` crema lino | `#0B1917` bosque profundo |
| Superficie | `#FFFCF6` papel cálido | `#142B26` |
| Tinta | `#18312B` | `#F4EFE5` |
| Tinta secundaria | `#4D6259` | `#C0D0C4` |
| Tinta atenuada | `#5B6F63` | `#97AEA0` |
| Primario | `#1D6555` bosque | `#7DC8B0` salvia luminosa |
| Acento cálido | `#D77550` brasa | `#F0A07F` melocotón |
| Oro semilla | `#E1B65D` | `#E9C46C` |
| Lila | `#82679C` | `#C3ABDC` |
| Cielo | `#477E9C` | `#8CB8D3` |

El texto atenuado elegido cumple contraste AA sobre el fondo claro (4,7:1) y sobre superficies. Los degradados protagonistas van de verde profundo a verde bosque y añaden un halo dorado, nunca un arcoíris.

### Gráficas

- Series claras: `#236C5B`, `#C86543`, `#4A7599`, `#A57B1F`, `#7B598F`, `#548777`, `#AA5A71`.
- Series oscuras: `#79C8AD`, `#F4A281`, `#91BADC`, `#E5C46F`, `#C5A8DC`, `#9AD2BF`, `#E4A0B4`.
- Secuencial oscura para constancia: `#1C3831 → #21423A → #2C5A4E → #3F7D6B → #72B9A2`.
- Barras desde cero; líneas para cambio en el tiempo; dispersión solo para relaciones; mapa de calor para patrones; sin radar ni gráficos 3D.
- El color nunca es la única codificación: etiquetas, patrones y resumen textual acompañan.

## 4. Tipografía

- **Fraunces** (SIL OFL) para títulos, cifras protagonistas, fechas y citas. Su contraste editorial y sus formas suaves aportan la calidez de cuaderno.
- **Manrope** (SIL OFL) para interfaz, etiquetas y datos. Geométrica, clara y legible en tamaños pequeños.
- Escala de referencia: display XL 36, display L 31, título 22, encabezado 15, cuerpo 14, cuerpo pequeño 12, leyenda 11, etiqueta superior 10 con mayúsculas y tracking amplio.
- En una implementación real, el cuerpo funcional no baja de 12 px; los rótulos decorativos de 10–11 px exigen contraste alto.
- Las fuentes incluidas están en [`fuente/fonts/`](fuente/fonts/). Se deben empaquetar con la app para funcionar sin red.

## 5. Retícula, espacio y forma

- Base de 4 px; pasos 4, 8, 12, 16, 20, 24, 32, 40, 56.
- Móvil de referencia: 390 px, margen 20–22, contenido a ancho completo. Escritorio: 1440 px, barra lateral 248, margen 38–40 y retícula de 12 columnas.
- Radios: tarjetas 24–28, héroe 30, chips 999, botones 16, tiles de icono 13.
- Dos niveles de elevación: tarjetas con sombra muy suave y elementos flotantes (navegación inferior, hoja) con sombra más amplia.
- Fondo con grano sutil (3–6 %), nunca textura ruidosa encima del texto.

## 6. Moldes de pantalla

### Portada atmosférica

Para `Hoy`, la cabecera de `Progreso`, `Diario` y `Dispositivos`. Una superficie oscura o degradada con ilustración vegetal, título en Fraunces, una cifra o mensaje principal y un máximo de una acción. El resto del contenido descansa sobre el fondo crema en tarjetas.

### Lista de registro

Para los hábitos de Hoy y los resultados. Fila de 56–62 px: icono en tile de color suave, nombre en negrita, subtítulo con meta o racha, acción circular a la derecha. La fila activa puede tener un fondo muy leve; nunca un borde grueso.

### Panel de datos

Toda gráfica vive en una tarjeta con título, periodo, visualización y una lectura corta. Una pregunta por tarjeta. En móvil se apilan; en escritorio forman una retícula de dos columnas. El máximo de gráficas simultáneas en móvil es dos antes de hacer scroll.

### Página editorial

El Diario usa número de día grande, mes en mayúsculas pequeñas, texto en Fraunces, etiquetas redondeadas, fotografía cálida y un resumen mensual al final. Se siente como una página de cuaderno, no como un formulario.

### Ajustes agrupados

Tarjetas con icono, título, estado y un control. El estado debe leerse sin abrir la opción (“Cada día · 3 copias guardadas”).

### Ayudante en pasos

Crear hábito en tres pasos como máximo. El paso 3 es opcional y se puede saltar. Los campos cambian según el tipo: nunca se pide una unidad a un Sí/No.

## 7. Componentes

- **Botón primario:** fondo `primary`, texto `onPrimary`, radio 16, altura 48–50, sombra verde suave.
- **Botón/acción circular:** 34–38 px, borde fino o fondo de superficie; el check completo usa el primario.
- **Chips:** píldora, activo con primario, inactivo con superficie y borde.
- **Tiles de icono:** 37 px móvil / 34 px escritorio, radio 13, fondos pastel por dominio y trazo del mismo tono más oscuro.
- **Etiquetas:** superficie verde suave, texto primario, 10–11 px, peso 800.
- **Navegación móvil:** barra flotante de 66 px, radio 23, cuatro destinos; el activo es una píldora primaria.
- **Barra lateral:** verde profundo, ítem activo en crema, icono en ocre; sin bordes duros.
- **Gráficas:** líneas de 2–2,2 px, puntos con borde del fondo, barras redondeadas arriba, grid punteado muy tenue, tooltip al tocar.

## 8. Movimiento

- Duraciones: 160 ms para respuesta, 220 ms para transición, 420 ms para entrada de una gráfica.
- Curva: `cubic-bezier(0.22, 1, 0.36, 1)`.
- El movimiento debe sentirse como una respiración: el héroe puede tener un desplazamiento de luz muy lento; las hojas no bailan sin parar.
- Un solo gesto protagonista por pantalla. Las gráficas aparecen una vez; no animan en bucle.
- Respetar `reduced-motion`: sustituir movimiento por cambios de opacidad.

## 9. Accesibilidad

- Objetivo táctil mínimo: 44 × 44 px, aunque el círculo visible sea menor.
- Contraste de texto AA en claro y noche; los colores de serie superan 3:1 sobre su superficie.
- No usar solo color para estados: icono, texto o patrón.
- Gráficas con resumen textual, etiquetas y acceso a los datos originales al tocar.
- Foco visible en escritorio; navegación completa por teclado.
- Diálogos con título, foco atrapado y cierre claro.
- Respetar tamaño de fuente del sistema; no bloquear el zoom.

## 10. Notas de implementación

- **Escritorio:** Rust + egui/egui_plot permite líneas, barras, puntos, mapas de calor, histogramas y diagramas de caja con interacción. La estética se consigue con temas, tipografía empaquetada y dibujo propio de la ilustración.
- **Android:** Jetpack Compose; Vico para líneas y columnas; mapas de calor y calendarios con Canvas de Compose. El gráfico circular de Vico es experimental: no debe ser un componente central.
- **Evitar:** Electron, WebView, Flutter, tarjetas de vidrio por todas partes, neón, sombras negras fuertes, gradientes morados genéricos, más de una fuente de display, emojis como iconos del sistema.
- Las maquetas son una dirección visual, no una especificación pixel-perfect de producción. Los datos, nombres y cifras son de ejemplo.

## 11. Revisión con Design Studio (ronda 16)

- `fuente/screens.html` y `fuente/tablero.html` pasan `check_design` sin problemas en **390×844** y **1440×1000** (`preview_page` + `check_design`), con sus etiquetas `dsh-design` y notas de negocio en `fuente/annotations.json`.
- **Tipografía:** se normalizó la escala a seis pasos (12, 14, 19, 24, 40 y 67 px) y se ajustaron alturas de línea para que los rótulos no se solapen. Los tamaños viejos se mapean al escalón inmediatamente inferior; las diferencias de jerarquía se conservan con peso, color y espaciado.
- **Móvil:** las tarjetas y teléfonos usan `max-width:100%`; en pantallas estrechas la maqueta reduce su ancho con `zoom` proporcional en lugar de desbordar. `screens.html` oculta las capturas de escritorio por debajo de 1100 px para que el recorrido siga siendo legible.
- **Tablero:** `tablero.html` se sirve a ancho completo con zoom proporcional (`calc((100vw - 24px) / 1900px)`); las cuatro capturas móviles se copiaron a `fuente/mockups/` y cargan desde ahí. Los grises y terracotas se oscurecieron hasta superar 4.5:1 sobre el fondo crema.
- **Áreas táctiles:** los enlaces «Ver todos» y «Añadir hábito» tienen `min-height:28px` y relleno vertical.
- La verificación visual con `look_design` se hizo a ambos tamaños: el teléfono de Hoy se lee sin recortes, el tablero cabe completo y las capturas de escritorio se escalan sin desbordamiento.

## 12. Archivos

- [`tokens.json`](tokens.json): paleta, tipografía, espacio, radios, movimiento.
- [`mockups/tablero-visual.png`](mockups/tablero-visual.png): tablero general con las cuatro pantallas móviles.
- [`mockups/01-hoy.png`](mockups/01-hoy.png)
- [`mockups/02-progreso.png`](mockups/02-progreso.png)
- [`mockups/03-diario.png`](mockups/03-diario.png)
- [`mockups/04-dispositivos.png`](mockups/04-dispositivos.png)
- [`mockups/05-escritorio.png`](mockups/05-escritorio.png)
- [`fuente/screens.html`](fuente/screens.html): fuente HTML/CSS de las pantallas.
- [`fuente/tablero.html`](fuente/tablero.html): fuente del tablero.
- [`referencias.md`](referencias.md): fuentes y notas.
