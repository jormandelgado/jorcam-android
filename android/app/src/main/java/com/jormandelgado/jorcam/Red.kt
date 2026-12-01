package com.jormandelgado.jorcam

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

/** Todo lo que tiene que ver con encontrar la computadora en la red Wi-Fi y pedirle permiso. */
object Red {
    data class Computadora(val host: String, val puerto: Int, val nombre: String)

    /**
     * La red Wi-Fi del teléfono. Es clave: si el Wi-Fi no tiene internet (muy común con routers sin conexión) y los datos móviles
     * están encendidos, Android manda el tráfico de las apps por los datos móviles y la computadora de la red local no se alcanza.
     * Atando las conexiones a esta red, se hablan siempre por el Wi-Fi.
     */
    @Suppress("DEPRECATION")
    fun wifi(ctx: Context): Network? {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        for (red in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(red) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return red
        }
        return null
    }

    /** Dirección de difusión de la red (por ejemplo 192.168.1.255), para preguntar a todos los equipos a la vez. */
    private fun difusion(ctx: Context, red: Network?): InetAddress? {
        if (red == null) return null
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val propiedades = cm.getLinkProperties(red) ?: return null
        for (enlace in propiedades.linkAddresses) {
            val direccion = enlace.address
            if (direccion is Inet4Address) {
                val b = direccion.address
                val prefijo = enlace.prefixLength
                val mascara = if (prefijo <= 0) 0 else (-1 shl (32 - prefijo))
                val ip = ((b[0].toInt() and 255) shl 24) or ((b[1].toInt() and 255) shl 16) or ((b[2].toInt() and 255) shl 8) or (b[3].toInt() and 255)
                val d = ip or mascara.inv()
                return InetAddress.getByAddress(byteArrayOf((d ushr 24).toByte(), (d ushr 16).toByte(), (d ushr 8).toByte(), d.toByte()))
            }
        }
        return null
    }

    /** Pregunta "JORCAM?" por la red y espera las respuestas: cada computadora con JorCam contesta con su nombre y su puerto. */
    fun buscar(ctx: Context, puertoBusqueda: Int = 8767, esperaMs: Int = 3500): List<Computadora> {
        val encontradas = LinkedHashMap<String, Computadora>()
        val red = wifi(ctx)
        val socket = DatagramSocket()
        try {
            socket.broadcast = true
            socket.soTimeout = 400
            try { red?.bindSocket(socket) } catch (e: Exception) { }
            val mensaje = "JORCAM?".toByteArray(Charsets.UTF_8)
            val destinos = ArrayList<InetAddress>()
            destinos.add(InetAddress.getByName("255.255.255.255"))
            difusion(ctx, red)?.let { destinos.add(it) }
            val limite = SystemClock.elapsedRealtime() + esperaMs
            var ultimoEnvio = -10_000L
            val buffer = ByteArray(512)
            while (SystemClock.elapsedRealtime() < limite) {
                val ahora = SystemClock.elapsedRealtime()
                if (ahora - ultimoEnvio >= 1000) { // se repite cada segundo por si se pierde algún paquete
                    for (d in destinos) {
                        try { socket.send(DatagramPacket(mensaje, mensaje.size, d, puertoBusqueda)) } catch (e: Exception) { }
                    }
                    ultimoEnvio = ahora
                }
                try {
                    val paquete = DatagramPacket(buffer, buffer.size)
                    socket.receive(paquete)
                    val datos = JSONObject(String(paquete.data, 0, paquete.length, Charsets.UTF_8))
                    val host = paquete.address.hostAddress
                    if (host != null) {
                        encontradas[host] = Computadora(host, datos.optInt("puerto", 8766), datos.optString("nombre", host))
                    }
                } catch (e: SocketTimeoutException) {
                } catch (e: Exception) {
                }
            }
        } finally {
            socket.close()
        }
        return encontradas.values.toList()
    }

    /** Pide permiso a la computadora (la persona lo acepta allá). Devuelve (código HTTP, llave o mensaje de error). */
    fun emparejar(ctx: Context, host: String, puerto: Int, nombre: String): Pair<Int, String> {
        return try {
            val url = URL("http://$host:$puerto/emparejar")
            val red = wifi(ctx)
            val c = (if (red != null) red.openConnection(url) else url.openConnection()) as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 6000
            c.readTimeout = 75_000 // la persona tiene tiempo de aceptar en la PC
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            val cuerpo = JSONObject().put("nombre", nombre).toString().toByteArray(Charsets.UTF_8)
            c.setFixedLengthStreamingMode(cuerpo.size)
            c.outputStream.use { it.write(cuerpo) }
            val codigo = c.responseCode
            val flujo = if (codigo in 200..299) c.inputStream else c.errorStream
            val texto = flujo?.bufferedReader()?.use { it.readText() } ?: ""
            c.disconnect()
            val json = try { JSONObject(texto) } catch (e: Exception) { JSONObject() }
            if (codigo == 200) Pair(200, json.optString("token", "")) else Pair(codigo, json.optString("error", ""))
        } catch (e: SocketTimeoutException) {
            Pair(-1, "timeout")
        } catch (e: Exception) {
            Pair(-2, e.javaClass.simpleName)
        }
    }
}
