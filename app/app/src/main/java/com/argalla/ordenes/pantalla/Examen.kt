package com.argalla.ordenes.pantalla

import android.os.SystemClock
import com.argalla.ordenes.App
import com.argalla.ordenes.Estado
import com.argalla.ordenes.Pendiente
import com.argalla.ordenes.Tono
import com.argalla.ordenes.ejecutar.tarjetaEnUso
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Solo en la versión de pruebas: deja que un examen automático (AndroidWorld, desde el PC por adb) le dé una tarea a la burbuja
 * como si se la dijeran, y sepa por un fichero cómo va: «corriendo», «espera» (una confirmación o una pregunta, con su texto) o
 * «fin» (con lo que contestó la app). El examen contesta como lo haría el dueño con [responde]. No cambia ninguna regla: lo que
 * pide confirmación la sigue pidiendo.
 *
 *   adb shell am broadcast -a com.argalla.ordenes.PRUEBA --es examen "tarea"      (empieza)
 *   adb shell am broadcast -a com.argalla.ordenes.PRUEBA --es responde si|no|texto (contesta a lo que espere)
 *   el estado: Android/data/com.argalla.ordenes/files/examen/estado.json
 */
class Examen(private val app: App, private val flotante: () -> Flotante?) {
    private val fichero = File(app.getExternalFilesDir("examen"), "estado.json")
    private var vigia: Job? = null
    private var tarea = 0

    fun empieza(texto: String) {
        vigia?.cancel()
        val n = ++tarea
        escribe(JSONObject().put("tarea", n).put("estado", "cargando"))
        vigia = app.ambito.launch {
            val se = app.sesion
            while (se.estado == Estado.CARGANDO) delay(300)
            if (se.estado != Estado.LISTO) { escribe(JSONObject().put("tarea", n).put("estado", "fin").put("error", "modelo: " + se.estado)); return@launch }
            // la orden anterior pudo dejar algo a medias: se suelta antes de empezar
            if (se.pendiente != null) se.descarta()
            while (se.ocupado) delay(300)
            // cada tarea empieza sin nada hablado antes: ya parada la anterior, para que lo que dijo al acabar no pase a esta
            se.conversacion.olvidaHilo()
            val desde = se.conversacion.siguienteLinea
            val t0 = SystemClock.elapsedRealtime()
            flotante()?.dicho(texto) ?: run { escribe(JSONObject().put("tarea", n).put("estado", "fin").put("error", "sin burbuja")); return@launch }
            var quietoDesde = 0L
            while (true) {
                delay(500)
                val ahora = SystemClock.elapsedRealtime()
                val lineas = JSONArray()
                se.lineas.filter { it.id >= desde && it.tono != Tono.USUARIO }.forEach { lineas.put(it.texto) }
                val base = JSONObject().put("tarea", n).put("segundos", (ahora - t0) / 1000.0).put("lineas", lineas)
                val tarjeta = tarjetaEnUso()
                val espera = tarjeta?.espera
                val p = se.pendiente
                when {
                    espera != null -> { quietoDesde = 0; escribe(base.put("estado", "espera").put("tipo", espera.first).put("texto", espera.second)) }
                    p != null -> { quietoDesde = 0; escribe(base.put("estado", "espera").put("tipo", if (p is Pendiente.Confirmar) "confirmar" else "pregunta").put("texto", p.pregunta)) }
                    se.ocupado || se.agenteEnMarcha || ahora - t0 < 2000 -> { quietoDesde = 0; escribe(base.put("estado", "corriendo")) }
                    else -> {
                        if (quietoDesde == 0L) quietoDesde = ahora
                        if (ahora - quietoDesde < 1500) { escribe(base.put("estado", "corriendo")); continue }
                        tarjeta?.ultimoFinal?.let { base.put("final", it) }
                        escribe(base.put("estado", "fin"))
                        return@launch
                    }
                }
            }
        }
    }

    /** Contesta como el dueño: «si»/«no» a una confirmación; a una pregunta, el texto (o «no» para cancelarla). */
    fun responde(r: String) {
        val si = r.trim().lowercase().let { it == "si" || it == "sí" || it == "yes" }
        val no = r.trim().lowercase().let { it == "no" || it.isEmpty() }
        val tarjeta = tarjetaEnUso()
        val espera = tarjeta?.espera
        val se = app.sesion
        when {
            espera?.first == "confirmar" -> tarjeta.respondeExamen(if (si) "si" else null)
            espera?.first == "pregunta" -> tarjeta.respondeExamen(if (no) null else r)
            se.pendiente is Pendiente.Confirmar -> if (si) se.confirma() else se.descarta()
            se.pendiente != null -> if (no) se.descarta() else se.recibe(r)
        }
    }

    private fun escribe(j: JSONObject) {
        val t = File(fichero.parentFile, "estado.tmp")
        t.writeText(j.toString())
        t.renameTo(fichero)
    }
}
