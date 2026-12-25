package com.argalla.ordenes.nucleo

import java.text.Normalizer

enum class Idioma { ES, EN }

data class Accion(val nombre: String, val datos: Map<String, String> = emptyMap()) {
    operator fun get(k: String): String? = datos[k]
}

/** Qué acciones existen, qué datos llevan y cuáles son imprescindibles. Debe coincidir con entreno/catalogo.py. */
object Catalogo {
    val acciones: Map<String, List<String>> = mapOf(
        "create_alarm" to listOf("time", "label"), "cancel_alarm" to listOf("time"), "show_alarms" to emptyList(),
        "set_timer" to listOf("duration", "label"), "create_event" to listOf("title", "when"), "show_calendar" to listOf("query", "when"),
        "delete_event" to listOf("title", "when"), "show_time" to listOf("place", "when"), "play_media" to listOf("query", "app"),
        "media_control" to listOf("action"), "whats_playing" to emptyList(), "volume" to listOf("direction", "amount"),
        "send_message" to listOf("to", "text", "app"), "send_email" to listOf("to", "body"), "read_messages" to listOf("from", "app"),
        "read_email" to listOf("from"), "reply" to listOf("text"), "make_call" to listOf("contact", "app"),
        "add_contact" to listOf("name", "number"), "find_contact" to listOf("name"), "take_photo" to listOf("camera"),
        "record_video" to listOf("camera"), "create_note" to listOf("text"), "show_notes" to listOf("query"),
        "add_to_list" to listOf("item", "list"), "remove_from_list" to listOf("item", "list"), "show_list" to listOf("list"),
        "create_list" to listOf("list"), "show_weather" to listOf("place", "when"), "navigate" to listOf("place"),
        "find_nearby" to listOf("query", "place"), "show_traffic" to listOf("place"), "web_search" to listOf("query"),
        "open_app" to listOf("app"), "toggle" to listOf("setting", "state"), "brightness" to listOf("direction", "amount"),
        "show_battery" to emptyList(), "open_settings" to listOf("section"), "take_screenshot" to emptyList(), "lock_screen" to emptyList(),
        "press" to listOf("target"), "type_text" to listOf("text"), "scroll" to listOf("direction"), "go" to listOf("where"),
        "read_screen" to emptyList(), "cancel" to emptyList(), "screen_task" to emptyList(), "chat" to emptyList(),
        // solo la pone Atajos: el modelo pequeño no la conoce ni se entrena (no está en entreno/catalogo.py)
        "phone_info" to listOf("what"),
    )

    val imprescindibles: Map<String, List<String>> = mapOf(
        "create_alarm" to listOf("time"), "set_timer" to listOf("duration"), "create_event" to listOf("title", "when"),
        "media_control" to listOf("action"), "volume" to listOf("direction"), "send_message" to listOf("to", "text"),
        "send_email" to listOf("to"), "reply" to listOf("text"), "make_call" to listOf("contact"), "find_contact" to listOf("name"),
        "create_note" to listOf("text"), "add_to_list" to listOf("item"), "remove_from_list" to listOf("item"), "create_list" to listOf("list"),
        "navigate" to listOf("place"), "open_app" to listOf("app"), "toggle" to listOf("setting", "state"), "brightness" to listOf("direction"),
        "press" to listOf("target"), "type_text" to listOf("text"), "scroll" to listOf("direction"), "go" to listOf("where"),
        "find_nearby" to listOf("query"),
    )

    /** Datos que no salen de la orden, sino de una lista cerrada. */
    private val fijos: Map<String, Set<String>> = mapOf(
        "media_control.action" to setOf("pause", "resume", "next", "previous"), "volume.direction" to setOf("up", "down", "mute", "unmute"),
        "brightness.direction" to setOf("up", "down"), "scroll.direction" to setOf("up", "down", "left", "right"),
        "toggle.state" to setOf("on", "off"), "take_photo.camera" to setOf("front", "back"), "record_video.camera" to setOf("front", "back"),
        "go.where" to setOf("back", "home", "recents", "notifications"), "phone_info.what" to setOf("android", "model", "storage"),
        "toggle.setting" to setOf(
            "wifi", "bluetooth", "mobile_data", "airplane_mode", "location", "dark_mode", "do_not_disturb", "battery_saver",
            "flashlight", "auto_rotate", "hotspot",
        ),
    )

    fun valoresFijos(accion: String, dato: String): Set<String>? = fijos["$accion.$dato"]
}

object Lector {
    private val llamada = Regex("<start_function_call>call:(\\w+)\\{(.*?)\\}<end_function_call>", RegexOption.DOT_MATCHES_ALL)
    private val dato = Regex("(\\w+):<escape>(.*?)<escape>", RegexOption.DOT_MATCHES_ALL)

    fun entrada(orden: String) = "<start_of_turn>user\n${limpia(orden)}<end_of_turn>\n<start_of_turn>model\n"

    /** Quita las marcas del modelo: nadie puede colar una acción escribiéndola o dictándola. */
    private fun limpia(s: String) = s.replace(Regex("<[^>]{0,40}>"), " ").replace(Regex("\\s+"), " ").trim()

    fun lee(salida: String): List<Accion> = llamada.findAll(salida).map { m ->
        Accion(m.groupValues[1], dato.findAll(m.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2].trim() })
    }.toList()
}

sealed interface Revision {
    data class Lista(val accion: Accion) : Revision
    data class Falta(val accion: Accion, val dato: String) : Revision
    data class Desconocida(val nombre: String) : Revision
}

/** El modelo puede equivocarse al copiar («Carla» → «Carabela»). Un dato que no está en la orden no se usa: se pregunta. */
object Comprobador {
    private val vacias = setOf("el", "la", "los", "las", "un", "una", "the", "a", "an", "al", "del", "de")

    fun llano(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun palabras(s: String) = llano(s).split(' ').filter { it.isNotEmpty() && it !in vacias }

    fun estaEn(orden: String, valor: String): Boolean {
        val o = palabras(orden)
        val trozos = valor.split(",").map(::palabras).filter { it.isNotEmpty() }
        return trozos.isNotEmpty() && trozos.all { t -> (0..o.size - t.size).any { o.subList(it, it + t.size) == t } }
    }

    /** En las horas el modelo puede unir dos trozos separados («lunes» … «a las seis»): basta con que esté cada palabra. */
    private fun estanLasPalabras(orden: String, valor: String): Boolean {
        val o = palabras(orden).toSet()
        val v = palabras(valor)
        return v.isNotEmpty() && v.all { it in o }
    }

    fun revisa(orden: String, a: Accion): Revision {
        val permitidos = Catalogo.acciones[a.nombre] ?: return Revision.Desconocida(a.nombre)
        val datos = a.datos.filter { (k, v) ->
            val fijos = Catalogo.valoresFijos(a.nombre, k)
            when {
                k !in permitidos || v.isBlank() -> false
                fijos != null -> v in fijos
                k == "when" || k == "time" -> estanLasPalabras(orden, v)
                else -> estaEn(orden, v)
            }
        }
        val limpia = Accion(a.nombre, datos)
        val falta = Catalogo.imprescindibles[a.nombre].orEmpty().firstOrNull { it !in datos }
        return if (falta != null) Revision.Falta(limpia, falta) else Revision.Lista(limpia)
    }
}
