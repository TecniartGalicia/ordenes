package com.argalla.ordenes.nucleo

import com.argalla.ordenes.nucleo.Guardia.Decision
import com.argalla.ordenes.nucleo.Guardia.Motivo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Qué pide confirmación y qué puede una voz desconocida: la tabla entera, para todas las acciones del catálogo. */
class GuardiaTest {
    private fun d(nombre: String, vararg datos: Pair<String, String>, voz: Boolean = true, tocaria: String? = null, telefono: Boolean = false) =
        Guardia.accion(Accion(nombre, datos.toMap()), voz, tocaria, telefono)

    @Test fun `lo que sale del telefono hacia otra persona o no se deshace se confirma con sus datos`() {
        assertEquals(Decision.Confirmar(Motivo.Mensaje("Lucía", "llego tarde")), d("send_message", "to" to "Lucía", "text" to "llego tarde"))
        assertEquals(Decision.Confirmar(Motivo.Correo("ana@x.es", "hola")), d("send_email", "to" to "ana@x.es", "body" to "hola"))
        assertEquals(Decision.Confirmar(Motivo.Respuesta("sí")), d("reply", "text" to "sí"))
        assertEquals(Decision.Confirmar(Motivo.Llamada("mamá")), d("make_call", "contact" to "mamá"))
        assertEquals(Decision.Confirmar(Motivo.Borrado("dentista")), d("delete_event", "title" to "dentista"))
    }

    @Test fun `todas las demas acciones van sin preguntar cuando habla el duenno`() {
        val delicadas = setOf("send_message", "send_email", "reply", "make_call", "delete_event")
        for (n in Catalogo.acciones.keys - delicadas) assertEquals(n, Decision.Adelante, d(n, "target" to "ajustes", tocaria = "Ajustes"))
    }

    @Test fun `una voz desconocida solo hace lo inofensivo, y la lista es esta y ninguna mas`() {
        // si alguien añade algo a lo inofensivo, esta lista tiene que cambiar a propósito
        val inofensivas = setOf(
            "show_time", "set_timer", "create_alarm", "volume", "brightness", "media_control", "play_media", "whats_playing", "show_weather",
            "web_search", "show_battery", "take_photo", "record_video", "chat", "cancel", "find_nearby", "show_traffic", "take_screenshot", "lock_screen",
        )
        for (n in Catalogo.acciones.keys + listOf("find_on_screen", "open_found")) {
            val esperada = if (n in inofensivas) Decision.Adelante else Decision.VozDesconocida
            assertEquals(n, esperada, d(n, "target" to "x", voz = false, tocaria = "Ajustes"))
        }
        assertEquals(Decision.Adelante, d("toggle", "setting" to "flashlight", "state" to "on", voz = false))
        assertEquals(Decision.VozDesconocida, d("toggle", "setting" to "wifi", "state" to "off", voz = false))
        // la versión y el espacio no enseñan nada del dueño; el nombre del móvil suele llevar el suyo («S25 de Andrés»)
        assertEquals(Decision.Adelante, d("phone_info", "what" to "android", voz = false))
        assertEquals(Decision.Adelante, d("phone_info", "what" to "storage", voz = false))
        assertEquals(Decision.VozDesconocida, d("phone_info", "what" to "model", voz = false))
    }

    @Test fun `pulsar se juzga por lo que se tocaria de verdad`() {
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("Pagar 23,10 €")), d("press", "target" to "el botón", tocaria = "Pagar 23,10 €"))
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("Enviar")), d("open_found", tocaria = "Enviar"))
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("600 12 34 56")), d("open_found", tocaria = "600 12 34 56"))
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("Lucía")), d("open_found", tocaria = "Lucía", telefono = true))
        assertEquals(Decision.Adelante, d("press", "target" to "ajustes", tocaria = "Ajustes"))
        assertEquals(Decision.Adelante, d("open_found", tocaria = "Netflix 15/11/2026 -12,99 €"))
        // si no se sabe qué se tocaría (la app de detrás está tapada, o aún carga), se pregunta con lo dicho
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("pagar")), d("press", "target" to "pagar"))
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("ajustes")), d("press", "target" to "ajustes"))
        // lo dicho también cuenta: «pulsa pagar» sobre «Toca aquí para completar tu pago ahora mismo»
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("Toca aquí para seguir con la operación ya")), d("press", "target" to "pagar", tocaria = "Toca aquí para seguir con la operación ya"))
        // una fila encontrada: basta con que una de sus casillas sea delicada
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("600 12 34 56 · Llamada perdida · ayer")), d("open_found", tocaria = "600 12 34 56 · Llamada perdida · ayer"))
    }

    @Test fun `aceptar u ok sin ver la pantalla se preguntan`() {
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("Aceptar")), d("press", "target" to "aceptar", tocaria = "Aceptar"))
        assertEquals(Decision.Confirmar(Motivo.Pulsacion("OK")), d("press", "target" to "ok", tocaria = "OK"))
    }

    @Test fun `el agente pregunta antes de abrir un banco o un gestor de contrasennas`() {
        val v = Vista("Inicio", emptyList())
        assertEquals(Guardia.Veredicto.CONFIRMAR, Guardia.mira(v, Paso.Abre("Bitwarden")))
        assertEquals(Guardia.Veredicto.CONFIRMAR, Guardia.mira(v, Paso.Abre("BBVA")))
        assertEquals(Guardia.Veredicto.ADELANTE, Guardia.mira(v, Paso.Abre("Ajustes")))
    }

    @Test fun `una voz desconocida no pulsa nada, aunque sea inofensivo`() {
        assertTrue(d("press", tocaria = "Ajustes", voz = false) is Decision.VozDesconocida)
    }
}
