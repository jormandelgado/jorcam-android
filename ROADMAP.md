# Hoja de ruta de JorCam

## PC v1.0.2 (entregada: conexión con la app de Android por USB o Wi-Fi con código, silencios gratuitos, rotación del video; pendiente de prueba)
Lo que sigue registrado y todavía NO está hecho (la vista previa en vivo ya se hizo en la 1.0.3):
1. **Vista previa en vivo en la ventana** (para encuadrarse y que un operador vea el video), conviviendo con la accesibilidad:
   - Cámara de la laptop: mostrar la imagen que ya recibe la página (hoy está oculta fuera de pantalla).
   - Cámara del teléfono: la imagen vive en la página del teléfono; hay que mandar fotogramas reducidos (unos 5 a 8 por segundo,
     360p) a la laptop para mostrarlos. Es un envío extra que se probará con cuidado para no restar cuadros a la grabación.
   - Accesibilidad: la imagen llevará una etiqueta corta ("Vista previa de la cámara") y no se leerá cada vez que cambie;
     habrá un interruptor "Mostrar vista previa" en Ajustes y un atajo de teclado.
2. Alinear la versión de PC con Android: los parámetros del recorte de silencios (agresividad y aire) pasarían a ser gratuitos; hoy en la PC siguen siendo Pro. **Confirmado por Jorman:** el recorte de silencios y todos sus parámetros son gratuitos en las dos plataformas.
3. Emojis en el título (hoy la casilla existe, pero la fuente puede no dibujarlos).
4. Clave atada a la computadora o verificación en línea (pedir a Payhip la integración alternativa).
5. Probar en Windows 10 y en una PC limpia; firma de código si se justifica.

## Android
- Compilación A: modo bolsillo básico (este paquete).
- Compilación B1: título, nombre del archivo y detección de rostro (Pro).
- Compilación B2: subtítulos con whisper.cpp y revisión por frases (Pro) — probada: compila, descarga el modelo y transcribe rápido en el Moto E40; falló la pantalla de revisión.
- Compilación B2.1: revisión corregida (botones arriba, Atrás, escuchar cada tramo), emojis y selector de modo.
- Compilación C: conexión con la PC por USB y Wi-Fi (el teléfono graba y manda el video a la PC al detener; la PC pone el audio, la sincronía, los silencios, el título y los subtítulos) — entregada junto con JorCam PC 1.0.2, pendiente de prueba.

## Android B2: revisión de subtítulos estilo TikTok
Una pantalla de revisión con un cuadro de texto independiente por cada frase detectada ("Subtítulo 1 de 12, del segundo 3 al 5"), más el título
editable arriba, y los botones Continuar y Cancelar.

## PC v1.0.3 y Android D: vista previa en vivo (entregadas, pendientes de prueba)
Laptop: la imagen de la cámara en la ventana, en espejo. Teléfono: fotogramas por USB o Wi-Fi, enderezados por la PC. La imagen no se lee con el lector de pantalla; hay un botón para activarla o desactivarla (Alt+9) y otro para girarla.

## PC v1.0.4 y Android E (entregadas, pendientes de prueba)
Visor vertical 9:16 para las dos cámaras sin botón de girar; video final con calidad constante (Alta, Equilibrada, Liviana) en vez de 14 Mbps fijos; el teléfono graba en HEVC para la PC si puede.
Pendiente de decidir después de medir los pesos reales: pasar también el video FINAL de la PC a HEVC (hevc_qsv), que pesa menos pero es menos compatible; y quitar el ajuste avanzado de orientación de la vista previa cuando se confirme que la automática acierta.

## Android F y PC 1.0.5: conexión estable (entregadas, pendientes de prueba)
Búsqueda automática por Wi-Fi con permiso aceptado en la PC (después se conecta sola), conexiones atadas a la red Wi-Fi, diagnósticos claros, reconexión, respaldo del video si se pierde la conexión, latencia visible, guía de depuración USB. Las fases F2 a F5 (textos por tramos, editor, pantalla verde, texto a voz) están descritas en PLAN_FASES.md.
