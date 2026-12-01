package com.jormandelgado.jorcam

import android.content.Intent
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Guía paso a paso (accesible con TalkBack) para activar las opciones de desarrollador y la depuración USB,
 * que hacen falta para conectar por cable. Cada vez que se vuelve a la app, se verifica sola y se anuncia el siguiente paso.
 */
class GuiaUSB(private val actividad: AppCompatActivity, private val decir: (String) -> Unit) {
    private val pantalla: View = actividad.findViewById(R.id.pantallaGuiaUSB)
    private val titulo: TextView = actividad.findViewById(R.id.guiaTitulo)
    private val texto: TextView = actividad.findViewById(R.id.guiaTexto)
    private val btnAbrir: Button = actividad.findViewById(R.id.btnGuiaAbrir)
    private val btnConectar: Button = actividad.findViewById(R.id.btnGuiaConectar)
    private val btnVolver: Button = actividad.findViewById(R.id.btnGuiaVolver)

    var alConectar: (() -> Unit)? = null
    var alCambiarAbierta: ((Boolean) -> Unit)? = null
    private var pasoMostrado = -1

    val abierta: Boolean
        get() = pantalla.visibility == View.VISIBLE

    fun opcionesDesarrollador(): Boolean =
        Settings.Global.getInt(actividad.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

    fun depuracionActiva(): Boolean =
        Settings.Global.getInt(actividad.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1

    private fun paso(): Int = if (!opcionesDesarrollador()) 0 else if (!depuracionActiva()) 1 else 2

    init {
        btnAbrir.setOnClickListener {
            when (paso()) {
                0 -> abrirAjustes(Settings.ACTION_DEVICE_INFO_SETTINGS)
                1 -> abrirAjustes(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                else -> {}
            }
        }
        btnConectar.setOnClickListener {
            cerrar()
            alConectar?.invoke()
        }
        btnVolver.setOnClickListener { cerrar() }
    }

    private fun abrirAjustes(accion: String) {
        try {
            actividad.startActivity(Intent(accion))
        } catch (e: Exception) {
            try { actividad.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (x: Exception) { }
        }
    }

    private fun ocultarFondo(ocultar: Boolean) {
        val valor = if (ocultar) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        for (id in listOf(R.id.panel, R.id.btnControles, R.id.pantallaPC)) actividad.findViewById<View>(id).importantForAccessibility = valor
    }

    fun mostrar() {
        pasoMostrado = -1
        ocultarFondo(true)
        pantalla.visibility = View.VISIBLE
        alCambiarAbierta?.invoke(true)
        actualizar()
    }

    /** Se llama al volver a la app desde los ajustes de Android. */
    fun verificar() {
        if (abierta) actualizar()
    }

    fun cerrar() {
        if (!abierta) return
        pantalla.visibility = View.GONE
        ocultarFondo(false)
        alCambiarAbierta?.invoke(false)
    }

    private fun actualizar() {
        val paso = paso()
        val cambio = paso != pasoMostrado
        val avanzo = pasoMostrado in 0 until paso
        pasoMostrado = paso
        when (paso) {
            0 -> {
                titulo.text = "Paso 1 de 3: activar las opciones para desarrolladores"
                texto.text = "1. Toca el botón Abrir información del teléfono.\n" +
                    "2. Busca la línea Número de compilación. En algunos teléfonos está dentro de Información de software.\n" +
                    "3. Tócala siete veces seguidas. Si tu teléfono tiene PIN o patrón, te lo pedirá. Al terminar dice: Ahora eres desarrollador.\n" +
                    "4. Vuelve a JorCam con el botón Atrás. JorCam lo comprueba solo."
                btnAbrir.text = "Abrir información del teléfono"
                btnAbrir.visibility = View.VISIBLE
                btnConectar.visibility = View.GONE
            }
            1 -> {
                titulo.text = "Paso 2 de 3: activar la depuración USB"
                texto.text = "1. Toca el botón Abrir opciones para desarrolladores.\n" +
                    "2. Si el interruptor principal está apagado, enciéndelo.\n" +
                    "3. Baja hasta Depuración por USB y actívala.\n" +
                    "4. Si pregunta si permites la depuración USB, toca Aceptar.\n" +
                    "5. Vuelve a JorCam con el botón Atrás. JorCam lo comprueba solo."
                btnAbrir.text = "Abrir opciones para desarrolladores"
                btnAbrir.visibility = View.VISIBLE
                btnConectar.visibility = View.GONE
            }
            else -> {
                titulo.text = "Paso 3 de 3: conectar el cable"
                texto.text = "La depuración USB ya está activada.\n" +
                    "1. Conecta el cable USB entre el teléfono y la computadora.\n" +
                    "2. Abre JorCam en la computadora.\n" +
                    "3. Cuando el teléfono pregunte si permites la depuración USB, marca Permitir siempre desde este equipo y toca Permitir.\n" +
                    "4. Toca el botón Conectar ahora."
                btnAbrir.visibility = View.GONE
                btnConectar.visibility = View.VISIBLE
            }
        }
        if (cambio) {
            val aviso = when {
                paso == 2 && avanzo -> "Listo, la depuración USB está activada. Último paso: conecta el cable y toca Conectar ahora."
                paso == 1 && avanzo -> "Opciones para desarrolladores activadas. Siguiente paso: activar la depuración USB."
                else -> titulo.text.toString()
            }
            decir(aviso)
        }
    }
}
