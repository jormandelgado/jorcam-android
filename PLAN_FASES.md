# JorCam — Plan por fases (PC y Android)

## Por qué por fases
Pediste cinco bloques grandes a la vez. Los tres últimos (editor con línea de tiempo, pantalla verde, texto a voz) equivalen a construir un editor de video
completo en dos plataformas. Cada pieza que hemos hecho hasta hoy necesitó al menos una vuelta de pruebas en tu teléfono (por ejemplo, la pantalla de revisión
de subtítulos se bloqueaba). Entregar todo junto, sin poder compilar ni probar aquí la parte de Android, arriesga justo lo que pediste proteger: lo que ya funciona.
Por eso: una fase a la vez, cada una probada por ti antes de seguir.

## Estado
| Fase | Contenido | Estado |
|---|---|---|
| F1 | Conexión estable (cable + Wi-Fi), guía de depuración USB, anuncios de conexión | **Entregada** (JorCam PC 1.0.5 + Android compilación F) |
| F2 | Varios textos por tramos de tiempo con estilo propio; posición por defecto configurable y ajustable | Pendiente |
| F3 | Editor: línea de tiempo al milisegundo, deshacer/rehacer, recortar, insertar videos e imágenes | Pendiente |
| F4 | Pantalla verde (chroma key) y fondos con imagen o video | Pendiente |
| F5 | Texto a voz con voces naturales, con o sin texto visible | Pendiente |

Orden recomendado: F2 → F5 → F3 → F4. F5 es pequeña e independiente; F3 es la grande; F4 depende de F3.

## Punto 3 (ubicación de títulos y subtítulos) — lo que ya existe
- Android y PC ya buscan la cara. Si no la encuentran, avisan ("No encontré tu cara; ...") y usan posiciones fijas.
- Falta (F2): elegir la posición por defecto, moverla después de grabar, y poner varios textos en distintos tramos.

## Arquitectura común: la "lista de ediciones" (EDL)
Todo el editor trabaja sobre un documento pequeño (JSON), que es lo que se deshace y se rehace. El video original nunca se toca hasta exportar.
```json
{ "version": 1, "fuente": "video.mp4", "duracion_ms": 61234,
  "cortes":   [ {"inicio_ms": 3200, "fin_ms": 4100} ],
  "textos":   [ {"id": "t1", "inicio_ms": 0, "fin_ms": 5000, "texto": "Hola", "fuente": "Gruesa (Arial Black)", "tam": 100, "color": "#FFFFFF", "posicion": "auto"} ],
  "medios":   [ {"id": "m1", "tipo": "imagen", "ruta": "...", "inicio_ms": 12000, "duracion_ms": 3000, "modo": "superponer",
                 "chroma": {"color": "#00FF00", "tolerancia": 0.35, "suavizado": 0.10} } ],
  "narracion":[ {"id": "n1", "texto": "...", "voz": "...", "inicio_ms": 0, "mostrar_texto": true} ] }
```
- **Deshacer/Rehacer:** pila de copias del documento (máximo 100). Botones "Deshacer" y "Rehacer" siempre visibles, con la acción anunciada ("Se deshizo: quitar el tramo de 3,2 a 4,1 segundos").
- **Línea de tiempo accesible (no es un dibujo arrastrable):** un campo con la posición exacta (minutos:segundos.milésimas) y botones -1 s, -100 ms, -10 ms, -1 ms, +1 ms, +10 ms, +100 ms, +1 s, más "Ir a...". Botones Marcar inicio y Marcar fin, y una lista de ediciones navegable con teclado y lector de pantalla, con Borrar en cada una.
- **Escuchar y ver el punto exacto:** un cuadro fijo del video en esa posición y un botón para oír un segundo a partir de ahí.

## F2 — Textos por tramos
- Cada texto tiene inicio y fin (con la misma línea de tiempo de precisión), fuente, tamaño y color propios, y posición automática (debajo/encima de la cara) o fija.
- PC: el motor de subtítulos que ya existe (ASS) admite estilos distintos por línea. Android: el dibujo de texto que ya existe (TextoSobreVideo) pasa a recibir una lista de textos.
- Si no hay cara: avisa y usa la posición por defecto elegida, que se puede mover después.

## F3 — Editor
- **PC:** la pantalla del editor se agrega al panel (ventana de Edge). Al exportar, JorCam genera la cadena de FFmpeg a partir del documento: cortes con trim y unión continua (ya existe para silencios), imágenes y videos con overlay y `enable='between(t,a,b)'`.
- **Android:** Media3 Composition: la secuencia principal sin los cortes y secuencias extra para los medios insertados; imágenes con la duración que elijas.
- **Riesgo:** la API de Media3 cambia entre versiones y no se puede comprobar sin compilar; se hará en pasos pequeños.

## F4 — Pantalla verde
- **PC:** filtro `chromakey` de FFmpeg (color, similitud y suavizado configurables), compuesto sobre el fondo elegido (imagen, video o el propio video).
- **Android:** no existe un efecto listo en Media3: hay que escribir un efecto propio con un shader (código de gráficos). Es la pieza más incierta de todo el plan; el borde suave y la tolerancia se afinan con pruebas visuales tuyas o de alguien que vea.

## F5 — Texto a voz
- **Android:** TextToSpeech con el motor de Google si está instalado (`com.google.android.tts`): lista de voces en español para elegir, botón de probar, y exportar la narración a un archivo de audio para ponerla en el video. Selector "Mostrar el texto mientras suena" u "Ocultar el texto, solo la voz".
- **Windows:** las voces de Google no existen en Windows. Para escuchar, el panel usa las voces del navegador (Edge trae voces naturales en línea; Chrome trae voces de Google en línea). Para exportar a audio dentro del video, solo sirven las voces instaladas en Windows (menos naturales). Habrá que decidir juntos.
- Las voces naturales de Google y de Edge necesitan internet y su calidad depende del teléfono y del navegador; no puedo garantizar cuáles tendrás.

## Accesibilidad (punto 2)
- F1 anuncia: cambio de modo, búsqueda, permiso, conexión, latencia, reconexión, pérdida de conexión, respaldo del video, pasos de la guía USB.
- En cada fase siguiente: todo control nuevo con etiqueta, orden de foco lógico, atajos en la PC, y anuncio de cada acción, progreso, error y fin.
- Pendiente de revisión en F2 a F5: un recorrido completo con NVDA, TalkBack y Jieshuo en cada pantalla nueva (no puedo probar con los lectores aquí; tus pruebas son la verificación real).
