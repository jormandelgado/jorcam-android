package com.jormandelgado.jorcam

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Modo "conectar con la computadora". La app hace lo mismo que la página del teléfono de JorCam de PC:
 *  - le dice a la PC qué cámaras tiene (y por dónde se conectó y con qué latencia);
 *  - escucha sus órdenes (abrir una cámara, grabar, pausar, reanudar, detener);
 *  - graba el video por su cuenta y, al detener, lo manda a la PC.
 * El audio definitivo lo graba la PC con su micrófono; el del teléfono es solo la referencia para sincronizar.
 * Durante una pausa el teléfono sigue grabando (igual que la página): la PC recorta esos intervalos.
 * Si se corta la conexión, intenta reconectar sola; si no puede mientras grababa, guarda el video en el teléfono.
 */
class ModoPC(
    private val ctx: Context,
    private val camara: CamaraRecorder,
    private val superficie: SurfaceView,
    private val carpeta: File,
    private val decir: (String) -> Unit,
    private val alCambiarEstado: (Boolean) -> Unit
) {
    @Volatile private var activo = false
    @Volatile var conectado = false
        private set
    @Volatile var grabando = false
        private set
    /** Último código HTTP que contestó la computadora (403 = no reconoce este teléfono). */
    @Volatile var ultimoHttp = 0
        private set
    var alRespaldar: ((File) -> Unit)? = null

    private var base = ""
    private var codigo = ""
    private var token = ""
    private var via = "usb"
    private var rttMs = 0.0
    private var hilo: Thread? = null
    @Volatile private var conexionOrden: HttpURLConnection? = null
    private var lista: List<CamaraRecorder.Info> = emptyList()
    @Volatile private var indice = -1
    @Volatile private var anchoPedido = 1920
    @Volatile private var inicioMs = 0L
    @Volatile private var pausaVista = 0L

    private fun etiqueta(i: CamaraRecorder.Info) = "camera ${i.id}, facing ${if (i.frontal) "front" else "back"}"

    // ------------------------------------------------------------------ conexión

    /** medio: "usb" o "wifi". Con Wi-Fi se manda la llave de confianza (token) o, en el modo manual, el código de 6 números. */
    fun conectar(host: String, puerto: Int, medio: String, claveWifi: String, llave: String, alTerminar: (Boolean, String) -> Unit) {
        desconectar()
        base = "http://$host:$puerto"
        via = medio
        codigo = claveWifi
        token = llave
        activo = true
        ultimoHttp = 0
        val nuevo = Thread {
            if (medio == "wifi" && Red.wifi(ctx) == null) {
                activo = false
                alTerminar(false, "El teléfono no está conectado a una red Wi-Fi. Conéctalo a la misma red que la computadora.")
                return@Thread
            }
            val fallo = probar()
            if (fallo != null) {
                activo = false
                alTerminar(false, fallo)
                return@Thread
            }
            lista = try { camara.listar() } catch (e: Exception) { emptyList() }
            if (lista.isEmpty()) {
                activo = false
                alTerminar(false, "No encontré cámaras en el teléfono.")
                return@Thread
            }
            conectado = true
            alCambiarEstado(true)
            alTerminar(true, "Conectado a la computadora ${if (medio == "wifi") "por Wi-Fi" else "por cable USB"}. Latencia: ${rttMs.toInt()} milisegundos. Ahora la controlas desde la PC.")
            enviarCamaras()
            Thread { bucleVista() }.start()
            bucle()
        }
        nuevo.name = "jorcam-pc"
        hilo = nuevo
        nuevo.start()
    }

    fun desconectar() {
        val estabaConectado = conectado
        activo = false
        conectado = false
        try { conexionOrden?.disconnect() } catch (e: Exception) { }
        hilo?.interrupt()
        hilo = null
        if (grabando) {
            grabando = false
            try { camara.detener()?.delete() } catch (e: Exception) { }
        }
        if (estabaConectado) alCambiarEstado(false)
    }

    /** Se perdió la conexión para siempre: si estaba grabando, el video no se pierde, se guarda en el teléfono. */
    private fun perder(mensaje: String) {
        if (!activo) return
        var respaldo: File? = null
        if (grabando) {
            grabando = false
            respaldo = try { camara.detener() } catch (e: Exception) { null }
        }
        decir(mensaje)
        activo = false
        conectado = false
        try { conexionOrden?.disconnect() } catch (e: Exception) { }
        hilo = null
        alCambiarEstado(false)
        if (respaldo != null) alRespaldar?.invoke(respaldo)
    }

    // ------------------------------------------------------------------ diagnóstico y prueba de la conexión

    private fun diagnosticarHttp(codigoHttp: Int): String = when (codigoHttp) {
        403 -> if (token.isNotEmpty()) {
            "La computadora ya no reconoce este teléfono. Vuelve a pulsar Buscar mi computadora por Wi-Fi para pedir permiso otra vez."
        } else {
            "El código no es correcto. Mira el código que muestra la computadora."
        }
        else -> "La computadora respondió con un error ($codigoHttp)."
    }

    private fun diagnosticar(e: Exception): String = when {
        e is SocketTimeoutException -> if (via == "wifi") {
            "La computadora no responde. Casi siempre es el firewall de Windows: en el panel de JorCam pulsa Abrir el firewall para el Wi-Fi. " +
                "Revisa también que los dos estén en la misma red Wi-Fi y que no sea una red de invitados."
        } else {
            "La computadora no responde por el cable. Revisa que JorCam esté abierto en la PC."
        }
        e is ConnectException -> if (via == "wifi") {
            "La computadora rechazó la conexión. Revisa que en JorCam esté activada la conexión por Wi-Fi."
        } else {
            "No hay conexión por el cable. Revisa que el cable esté conectado, que la depuración USB esté activada y que JorCam esté abierto " +
                "en la PC con la opción Con la app JorCam para Android. Si falta algo, toca Ayuda para activar la depuración USB."
        }
        e is UnknownHostException -> "No encuentro esa dirección. Revísala."
        else -> "No pude conectar con la computadora (${e.javaClass.simpleName})."
    }

    /** Prueba la conexión tres veces (y mide la latencia). Devuelve null si todo va bien, o el motivo del fallo. */
    private fun probar(): String? {
        val tiempos = ArrayList<Double>()
        for (i in 0 until 3) {
            val inicio = SystemClock.elapsedRealtimeNanos()
            try {
                val c = abrir("/hola", "GET", 6000)
                val respuesta = c.responseCode
                ultimoHttp = respuesta
                if (respuesta != 200) {
                    c.disconnect()
                    return diagnosticarHttp(respuesta)
                }
                c.inputStream.use { it.readBytes() }
                c.disconnect()
            } catch (e: Exception) {
                return diagnosticar(e)
            }
            tiempos.add((SystemClock.elapsedRealtimeNanos() - inicio) / 1_000_000.0)
        }
        tiempos.sort()
        rttMs = tiempos[1]
        return null
    }

    private fun enviarCamaras() {
        val camaras = JSONArray()
        for (c in lista) {
            camaras.put(JSONObject().put("etiqueta", etiqueta(c)).put("ancho", c.ancho).put("alto", c.alto).put("fps", 30))
        }
        evento(
            JSONObject().put("tipo", "camaras").put("lista", camaras)
                .put("via", via).put("nombre", Build.MODEL).put("rtt", rttMs)
        )
    }

    // ------------------------------------------------------------------ red

    private fun abrir(ruta: String, metodo: String, lectura: Int): HttpURLConnection {
        val url = URL(base + ruta)
        val red = if (via == "wifi") Red.wifi(ctx) else null // atado al Wi-Fi aunque los datos móviles estén encendidos
        val c = (if (red != null) red.openConnection(url) else url.openConnection()) as HttpURLConnection
        c.requestMethod = metodo
        c.connectTimeout = 6000
        c.readTimeout = lectura
        c.useCaches = false
        if (token.isNotEmpty()) {
            c.setRequestProperty("X-JorCam-Token", token)
        } else if (codigo.isNotEmpty()) {
            c.setRequestProperty("X-JorCam-Codigo", codigo)
        }
        return c
    }

    private fun evento(datos: JSONObject) {
        try {
            datos.put("cliente", "telefono")
            val bytes = datos.toString().toByteArray(Charsets.UTF_8)
            val c = abrir("/evento", "POST", 10_000)
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            c.responseCode
            c.disconnect()
        } catch (e: Exception) {
        }
    }

    private fun pedirOrden(): JSONObject? {
        val c = abrir("/orden?c=telefono", "GET", 25_000)
        conexionOrden = c
        return try {
            if (c.responseCode != 200) return null
            val texto = c.inputStream.bufferedReader().use { it.readText() }
            JSONObject(texto)
        } finally {
            c.disconnect()
            conexionOrden = null
        }
    }

    private fun subirVideo(archivo: File): Boolean {
        return try {
            val c = abrir("/chunk", "POST", 180_000)
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.setFixedLengthStreamingMode(archivo.length())
            archivo.inputStream().use { entrada -> c.outputStream.use { salida -> entrada.copyTo(salida, 64 * 1024) } }
            val ok = c.responseCode == 200
            c.disconnect()
            ok
        } catch (e: Exception) {
            false
        }
    }

    // ------------------------------------------------------------------ órdenes de la PC

    private fun bucle() {
        var fallos = 0
        while (activo) {
            val orden: JSONObject? = try { pedirOrden() } catch (e: Exception) { null }
            if (!activo) break
            if (orden == null) {
                fallos++
                if (fallos >= 4) {
                    if (!reconectar()) {
                        perder("No se pudo recuperar la conexión con la computadora.")
                        break
                    }
                    fallos = 0
                }
                try { Thread.sleep(1000) } catch (e: InterruptedException) { break }
                continue
            }
            fallos = 0
            try {
                manejar(orden)
            } catch (e: Exception) {
                evento(JSONObject().put("tipo", "error").put("mensaje", "Teléfono: ${e.message}"))
            }
        }
    }

    /** Intenta recuperar la conexión durante un minuto. Si estaba grabando, la grabación sigue mientras tanto. */
    private fun reconectar(): Boolean {
        decir("Se perdió la conexión con la computadora. Intentando reconectar.")
        for (intento in 1..20) {
            if (!activo) return false
            try { Thread.sleep(3000) } catch (e: InterruptedException) { return false }
            if (probar() == null) {
                decir("Conexión recuperada.")
                enviarCamaras()
                return true
            }
            if (ultimoHttp == 403) return false // la computadora ya no reconoce este teléfono: no tiene sentido seguir
            if (intento % 5 == 0) decir("Sigo intentando reconectar. Intento $intento de 20.")
        }
        return false
    }

    private fun segundos(): Double = (SystemClock.elapsedRealtime() - inicioMs) / 1000.0

    private fun manejar(o: JSONObject) {
        when (o.optString("orden")) {
            "camara" -> if (!grabando) {
                val i = o.optInt("indice", 0)
                val info = lista.getOrNull(i) ?: return
                indice = i
                anchoPedido = o.optInt("ancho", 1920)
                camara.abrirId(info.id, anchoPedido)
            }
            "cerrar" -> if (!grabando) camara.cerrar()
            "grabar" -> {
                val archivo = File(carpeta, "pc_${System.currentTimeMillis()}.mp4")
                try {
                    camara.empezar(archivo, null, true) // máxima calidad; el micrófono del teléfono solo sirve de referencia
                } catch (e: Exception) {
                    evento(JSONObject().put("tipo", "error").put("mensaje", "No se pudo empezar a grabar: ${e.message}"))
                }
            }
            "pausar" -> if (grabando) evento(JSONObject().put("tipo", "pausa").put("t", segundos()))
            "reanudar" -> if (grabando) evento(JSONObject().put("tipo", "reanuda").put("t", segundos()))
            "detener" -> if (grabando) {
                val duracion = segundos()
                val archivo = cerrarGrabacion()
                enviarGrabacion(archivo, duracion, o.optBoolean("descartar", false))
            }
        }
    }

    /** Detiene la grabación del teléfono y devuelve el archivo (esto debe hacerse antes de cerrar la cámara). */
    private fun cerrarGrabacion(): File? {
        grabando = false
        return camara.detener()
    }

    private fun enviarGrabacion(archivo: File?, duracion: Double, descartar: Boolean) {
        if (archivo != null && !descartar) {
            decir("Enviando el video a la computadora.")
            if (!subirVideo(archivo)) {
                decir("No se pudo enviar el video completo a la computadora. Se guarda una copia en tu teléfono.")
                alRespaldar?.invoke(archivo)
                evento(JSONObject().put("tipo", "detenido").put("duracion", duracion).put("fps_vista", 0.0))
                return
            }
        }
        archivo?.delete()
        evento(JSONObject().put("tipo", "detenido").put("duracion", duracion).put("fps_vista", 0.0))
    }

    // ------------------------------------------------------------------ vista previa en la PC

    /**
     * Manda a la PC fotogramas pequeños (unos 4 por segundo) de lo que ve la cámara, para que se pueda encuadrar desde la computadora.
     * Se copian de la pantalla con PixelCopy, sin tocar la cámara ni la grabación. Si la PC no quiere vista previa, se pausa.
     */
    private fun bucleVista() {
        val hiloVista = HandlerThread("jorcam-vista")
        hiloVista.start()
        val manejador = Handler(hiloVista.looper)
        try {
            while (activo) {
                val ahora = SystemClock.elapsedRealtime()
                if (conectado && camara.abierta && ahora >= pausaVista) {
                    try { capturarYEnviar(manejador) } catch (e: Exception) { }
                }
                try { Thread.sleep(150) } catch (e: InterruptedException) { break }
            }
        } finally {
            hiloVista.quitSafely()
        }
    }

    private fun capturarYEnviar(manejador: Handler) {
        if (!superficie.holder.surface.isValid || superficie.width == 0 || superficie.height == 0) return
        // El fotograma se pide con la forma de la pantalla (vertical 9:16) y ya derecho; la PC no tiene que girarlo.
        val ancho = 540
        val alto = maxOf(ancho * superficie.height / superficie.width, 1)
        val destino = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        val resultado = AtomicInteger(-1)
        val listo = CountDownLatch(1)
        PixelCopy.request(superficie, destino, PixelCopy.OnPixelCopyFinishedListener { r ->
            resultado.set(r)
            listo.countDown()
        }, manejador)
        if (!listo.await(1, TimeUnit.SECONDS) || resultado.get() != PixelCopy.SUCCESS) {
            destino.recycle()
            return
        }
        val salida = ByteArrayOutputStream()
        destino.compress(Bitmap.CompressFormat.JPEG, 60, salida)
        destino.recycle()
        enviarVista(salida.toByteArray())
    }

    private fun enviarVista(bytes: ByteArray) {
        try {
            val c = abrir("/vista", "POST", 4000)
            c.doOutput = true
            c.setRequestProperty("Content-Type", "image/jpeg")
            c.setRequestProperty("X-Giro", "0") // ya viene derecho
            c.setRequestProperty("X-Espejo", if (camara.frontal) "1" else "0")
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val respuesta = if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else "0"
            c.disconnect()
            if (respuesta.trim() == "0") pausaVista = SystemClock.elapsedRealtime() + 4000
        } catch (e: Exception) {
        }
    }

    // ------------------------------------------------------------------ avisos de la cámara

    fun alCamaraAbierta() {
        if (!conectado) return
        val info = lista.getOrNull(indice) ?: return
        Thread {
            evento(
                JSONObject().put("tipo", "camara").put("indice", indice).put("etiqueta", etiqueta(info))
                    .put("ancho", camara.tamanoVideo.width).put("alto", camara.tamanoVideo.height).put("fps", 30)
            )
        }.start()
    }

    fun alIniciado() {
        inicioMs = SystemClock.elapsedRealtime()
        grabando = true
        Thread { evento(JSONObject().put("tipo", "iniciado").put("mime", "video/mp4")) }.start()
    }

    fun alError(mensaje: String) {
        if (!conectado) return
        Thread { evento(JSONObject().put("tipo", "error").put("mensaje", mensaje)) }.start()
    }

    /** La app pasa a segundo plano: si estaba grabando, se detiene lo grabado y se manda a la PC (la cámara se va a cerrar). */
    fun alSalirDeApp() {
        if (!conectado || !grabando) return
        val duracion = segundos()
        val archivo = cerrarGrabacion()
        Thread { enviarGrabacion(archivo, duracion, false) }.start()
    }

    /** La app vuelve a primer plano: se vuelve a abrir la cámara que la PC tenía elegida. */
    fun reabrirCamara() {
        if (!conectado || grabando) return
        val info = lista.getOrNull(indice) ?: return
        camara.abrirId(info.id, anchoPedido)
    }
}
