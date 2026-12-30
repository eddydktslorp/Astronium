# Astronium: alcance, flujos y arquitectura

**Decisión 04 · 30 de diciembre de 2026**

## 1. La app que vamos a construir

Astronium es una aplicación **todo en uno** de seguimiento personal. Reúne en un mismo lugar:

- hábitos de sí/no y hábitos numéricos;
- un diario con texto, etiquetas y fotos;
- un sistema de progreso con varias familias de gráficas;
- sincronización entre el portátil y Android por la red local;
- copias de seguridad automáticas en una carpeta elegida por la persona.

La app es explícitamente visual: no busca ser minimalista ni tampoco un panel saturado. Toma la calma y la profundidad de las apps de sueño, la claridad de los buenos rastreadores de hábitos y la expresividad de las apps de bienestar bien diseñadas.

**No es** una red social, un asistente de IA, una app clínica ni un gestor financiero. Esa frontera se mantiene.

## 2. Lo que aprendimos de Loop Habit Tracker

Loop es la referencia más cercana y merece respeto. No aspiramos a reemplazarlo: si Loop resuelve un caso de uso, está bien usarlo. Astronium apunta a quien necesita, además, una app de escritorio, sincronización local y un sistema de análisis más amplio.

Del repositorio de Loop (rama `dev`, consultada el 30 de diciembre de 2026) conviene adoptar estas decisiones de organización:

- **Separación núcleo / plataforma.** `uhabits-core` contiene modelos, repositorios, comandos y presentadores; `uhabits-android` contiene la interfaz, notificaciones, widgets y servicios del sistema.
- **Datos originales frente a datos derivados.** El modelo guarda las entradas originales y calcula entradas, puntuaciones y rachas. Astronium debe hacer lo mismo.
- **Dos tipos de hábito bien resueltos.** Loop ya tiene Sí/No y numéricos, unidad, objetivo “al menos / como máximo” y frecuencia como fracción. No necesitamos cinco motores distintos.
- **Gráficas probadas.** Tiene vista de calendario, barras, puntuación, racha, frecuencia y objetivo; además, pruebas y capturas de referencia.
- **Proceso de contribución.** La [guía de Loop](https://github.com/iSoron/uhabits/blob/dev/docs/GUIDELINES.md) pide cambios pequeños, discutir las funciones grandes antes de codificar y enseñar maquetas antes de programar interfaces.

Los huecos que deja Loop también son claros:

- La [sincronización (#702)](https://github.com/iSoron/uhabits/issues/702) está cerrada como no planificada. El propio informe cuenta que una versión alfa se retiró por inmadurez.
- Las [copias automáticas en una carpeta elegida (#2419)](https://github.com/iSoron/uhabits/issues/2419) siguen abiertas. Los usuarios piden frecuencia, retención de las últimas N copias, exportación CSV y un botón manual.
- La [multiplataforma (#486)](https://github.com/iSoron/uhabits/issues/486) también quedó cerrada como no planificada.

**Conclusión:** Loop demuestra que el foco funciona. Astronium no debe añadir módulos para “ganarle”; debe cubrir bien el recorrido que Loop deja pendiente: varios dispositivos, escritorio, respaldo automático, diario y análisis cruzado.

## 3. Alcance 1.0

“Todo en uno” significa **todo el ciclo de seguimiento personal dentro de los límites acordados**, no todo lo imaginable. Se construye por fases, pero forma parte de una sola app.

### Incluido

| Área | Qué incluye |
|---|---|
| **Hábitos** | Sí/No y numéricos. El numérico admite unidad, objetivo, dirección “al menos / como máximo” y una plantilla de entrada: cantidad, duración o escala. |
| **Programación** | Diario, días fijos de la semana o N veces por semana. Pausa y archivo. Historial de cambios de frecuencia y objetivo. |
| **Registro** | Vista Hoy, alta y edición, deshacer, incrementos rápidos en cantidades, nota por registro y etiquetas. |
| **Recordatorios** | Varios recordatorios por hábito, posponer, marcar desde la notificación y sonido del sistema. |
| **Diario** | Una página por día: texto, etiquetas, hasta tres fotos opcionales y búsqueda. No es un módulo clínico ni un medidor de ánimo. |
| **Progreso** | Racha actual y mejor racha, índice de constancia, porcentaje de cumplimiento, calendario de intensidad, barras, líneas con objetivo, histogramas, dispersión y patrones por día u hora. |
| **Resúmenes** | Frases derivadas de reglas locales (“los domingos registras menos”, “esta semana superaste tu promedio”) calculadas en el dispositivo. |
| **Temas** | Modo claro y modo noche; varias atmósferas curadas: Amanecer, Selva, Río y Noche. Sin editor infinito de colores. |
| **Sincronización** | Portátil anfitrión y clientes Android en la misma red; trabajo offline; emparejamiento por QR; transporte cifrado. |
| **Respaldos** | Copia automática en una carpeta elegida, retención configurable, exportación e importación total y CSV. |
| **Detalles** | Accesibilidad, reducir movimiento, iconos y colores por hábito, búsqueda y estados vacíos cuidados. |

### Aplazado

- Widgets de Android.
- Importación de CSV o SQLite de Loop.
- Sincronización por internet sin VPN o red privada.
- Más de un portátil anfitrión.

### Eliminado

- Bloqueo con huella o bloqueo de la app.

### Fuera

- Nube propia, cuentas, comunidad, chat, retos sociales y clasificaciones.
- IA generativa, asistente y creación por lenguaje natural.
- Gestión de dinero, anuncios, suscripciones, compras o funciones premium.
- Consejo médico, diagnóstico, terapia y cronologías clínicas.
- Módulos separados de ánimo, sueño o lectura.
- Cronómetros en segundo plano, bloques de tiempo y calendarios complejos.

## 4. Mapa de pantallas y flujo

### Navegación principal

- **Móvil:** cuatro pestañas inferiores: `Hoy`, `Hábitos`, `Progreso`, `Diario`. Ajustes se abre desde el engranaje de la cabecera.
- **Escritorio:** barra lateral con `Hoy`, `Hábitos`, `Progreso`, `Diario`, `Dispositivos` y `Ajustes`.

La sincronización y el respaldo viven en **Ajustes → Dispositivos y respaldo**. No son una pestaña principal; el usuario no debe pensar en protocolos mientras registra un hábito.

### Recorridos

1. **Primer uso.** Bienvenida breve y opcional. Se puede crear un hábito o importar una copia; nunca un cuestionario largo obligatorio.
2. **Crear hábito.** Tres pasos: nombre, icono y modalidad → frecuencia y objetivo → recordatorio opcional. La interfaz solo pide los campos que aplican al tipo elegido.
3. **Hoy.** Se ven los pendientes y los completados. Un toque registra un Sí/No; el numérico abre el teclado adecuado. “Deshacer” aparece de inmediato. La nota es opcional.
4. **Detalle de hábito.** Resumen, gráfica adecuada al tipo, calendario e historial editable. Tocar un día permite corregir el registro.
5. **Diario.** Página del día con fecha, texto, etiquetas, fotos y entradas anteriores. Las fotos se recomprimen localmente y se pueden excluir de las copias.
6. **Progreso.** Selección de periodo y granularidad; tarjeta de resumen, mapa de constancia, gráficas por hábito y lecturas guiadas. No se muestran tipos de gráfica que no correspondan al dato.
7. **Dispositivos.** Portátil anfitrión, este teléfono, estado, “Sincronizar ahora”, emparejamiento por QR y respaldo automático.

### Moldes de pantalla

| Molde | Uso | Reglas |
|---|---|---|
| **Portada atmosférica** | Hoy, cabecera de Progreso, Dispositivos | Una ilustración o degradado protagonista, un dato grande, como máximo una acción principal. |
| **Lista de registro** | Hábitos de Hoy, resultados de búsqueda | Filas de 56–62 px, icono en tile, dos líneas de texto, una acción clara. |
| **Panel de datos** | Tarjetas de gráficas | Título, periodo, visualización, lectura breve. Una sola pregunta por tarjeta. |
| **Página editorial** | Diario | Fecha grande en serif, texto en Fraunces, etiquetas y una imagen opcional. |
| **Ajustes agrupados** | Ajustes, Dispositivos | Tarjetas con icono, título, estado y un solo control. |
| **Ayudante en pasos** | Crear o editar hábito | Máximo tres pasos, valores por defecto y salida a “Crear” en todo momento. |

## 5. Modelo de datos

### Entidades

- **Hábito:** identidad estable, nombre, tipo (`checkbox` o `numeric`), unidad, objetivo, dirección, icono, color, estado archivado y versión actual de su programación.
- **Revisión de hábito:** frecuencia, objetivo y fechas de vigencia. Las gráficas aplican la revisión que estaba activa en cada día.
- **Registro de hábito:** operación con identidad, hábito, fecha local, instante, valor, nota y dispositivo. Para cantidades se guardan incrementos; para Sí/No, activaciones y desactivaciones. La vista diaria es una agregación.
- **Etiqueta:** nombre normalizado y color; se aplica a registros y páginas del diario.
- **Entrada de diario:** fecha, texto, etiquetas, fotos y revisiones. Si dos dispositivos editan el mismo día sin conexión, se conserva una copia de conflicto visible en lugar de perder texto.
- **Foto:** archivo direccionado por hash, miniatura local, referencia desde la entrada. Se comprime antes de guardar y se transfiere por separado en la sincronización.
- **Operación de salida:** alta, cambio, incremento o borrado con sello lógico; cola persistente en la misma transacción que el cambio local.

### Reglas

- Los identificadores se generan en el dispositivo; no hay autoincrementales compartidos.
- Las rachas, porcentajes y promedios son **derivados**: nunca se envían como verdad.
- Un día sin registro no es un cero ni un fallo. El cumplimiento solo se calcula sobre días programados.
- Los cambios de programación no reescriben el pasado.
- Los datos guardados en el dispositivo se pueden exportar completos en JSON y en CSV.

## 6. Sistema

```text
 Android · Kotlin + Compose             Escritorio · Rust + egui
 interfaz, gráficas, notificaciones     interfaz, gráficas, archivos
               │                                      │
      dominio + métricas                    dominio + métricas
               │                                      │
    SQLite local + outbox                 SQLite local + outbox
               └──── sincronización LAN ──────────────┘
                          anfitrión: portátil
                                  │
     respaldo automático → carpeta local o nube personal del usuario
```

### Capas

- **Núcleo:** modelos, reglas de frecuencia y objetivos, cálculo de cumplimiento, rachas y series para gráficas. No conoce la interfaz.
- **Datos:** SQLite en ambas plataformas, migraciones versionadas, repositorios y cola de salida.
- **Sincronización:** protocolo versionado, emparejamiento, transporte cifrado, merges deterministas y transferencia de fotos.
- **Respaldo:** instantáneas completas y exportaciones portables; no depende de que la sincronización esté activa.
- **Presentación:** pantallas, componentes y gráficas. El núcleo entrega series ya calculadas; la interfaz solo las dibuja.
- **Plataforma:** notificaciones, selector de archivos, red local, cámara y permisos.

### Decisiones de sincronización

- El portátil anfitrión atiende a uno o varios Android en la red local. Cada dispositivo puede registrar y editar sin conexión.
- La primera vinculación usa un QR temporal. El transporte va cifrado y autenticado; no se envían datos de salud en claro.
- Se intercambian operaciones idempotentes, no archivos de base de datos. Un reintento no duplica un registro.
- Las cantidades se suman por operaciones; las ediciones y borrados usan sellos lógicos con desempate por dispositivo.
- Las fotos se transfieren por contenido y se reanudan; los textos en conflicto se preservan.
- El estado de sincronización solo promete lo que puede cumplir: ambos dispositivos despiertos, app abierta y misma red.
- No habrá servidor de internet en esta etapa. Quien necesite acceso remoto podrá usar una VPN o red privada propia.

### Respaldo

- Frecuencia configurable, retención de las últimas N copias y botón “Copiar ahora”.
- La carpeta puede estar dentro de un servicio de nube personal; Astronium no gestiona esa nube.
- Exportación JSON completa, CSV por tablas y copia opcional de fotos.
- Importar nunca reemplaza datos sin una vista previa y confirmación.
- El cifrado con contraseña se puede activar; el bloqueo de la app no forma parte del producto.

## 7. Organización del proyecto

```text
astronium/
├─ docs/          alcance, arquitectura, sincronización y decisiones
├─ protocol/      esquemas JSON y casos de prueba compartidos
├─ desktop/       Rust: núcleo, almacenamiento, sincronización, interfaz
├─ android/       Kotlin/Gradle: núcleo, datos, sincronización, interfaz
├─ design/        tokens, maquetas, fuentes y referencias
└─ scripts/       construcción, verificación y publicación
```

En el MVP, Rust y Kotlin implementan el mismo contrato por separado. No se comparte código de dominio entre plataformas: se comparten esquema, ejemplos y casos de prueba. Si la duplicación se vuelve costosa, se valorará un núcleo Rust con UniFFI, pero no es una condición para comenzar.

Licencia vigente desde la versión 1.0.0: **Licencia No Comercial de Astronium 1.0**, con atribución a eddydktslorp y sin uso comercial; el texto está en `LICENSE`. La propuesta histórica era GPLv3, pero se sustituyó para exigir atribución y evitar la reventa.

## 8. Orden de construcción

1. **Cerrar especificación y maquetas:** flujos restantes, tokens, modelo y protocolo.
2. **Rebanada local en Android:** crear hábito, Hoy, registro, detalle, calendario, barras, exportación.
3. **Escritorio local:** mismas reglas, interfaz nativa, diario y gráficas básicas.
4. **Sincronización LAN:** emparejamiento, operaciones offline, conflictos, fotos.
5. **Respaldo automático:** carpeta, retención, restauración.
6. **Riqueza:** diario con fotos, más gráficas, resúmenes, varios recordatorios, temas.
7. **Pulido:** accesibilidad, rendimiento, estados vacíos y pruebas en dispositivos reales.

Los widgets y la importación desde Loop no entran en esta secuencia hasta nueva decisión.
