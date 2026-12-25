package com.argalla.ordenes.nucleo

import org.json.JSONObject

/**
 * Quién decide una orden (plan del asistente, fase 1: «dos cerebros, y el grande manda»).
 *
 * El modelo pequeño solo sabe 45 acciones y mete cualquier otra frase en la que más se parece («hola» acababa en una búsqueda).
 * Su respuesta se usa solo si la orden es claramente suya: acciones que hace bien, sin que sobre una parte de la orden que la
 * acción no explica, y si es una pregunta, una acción de consultar. Todo lo demás lo decide el agente, con la pantalla delante.
 *
 * Qué palabras «explica» cada acción sale de los datos de entrenamiento (`entreno/reflejo_vocabulario.py` → `assets/reflejo.json`).
 */
class Reflejo(private val vocabulario: Map<String, Set<String>>, private val vacias: Set<String>) {

    sealed interface Decision {
        data object Suya : Decision
        data class Cabeza(val motivo: String) : Decision
    }

    fun decide(orden: String, acciones: List<Accion>): Decision {
        if (acciones.isEmpty()) return Decision.Cabeza("no entendió nada")
        acciones.firstOrNull { it.nombre in NUNCA }?.let { return Decision.Cabeza(it.nombre) }
        val llana = Comprobador.llano(orden)
        // buscar «en internet» es suyo; «¿qué es lo último de El País?» no: hay que abrirlo y leerlo
        if (acciones.any { it.nombre == "web_search" } && !INTERNET.containsMatchIn(llana)) return Decision.Cabeza("pregunta para internet")
        if (esPregunta(orden, llana) && acciones.none { it.nombre in CONSULTA }) return Decision.Cabeza("pregunta")
        val sobran = sobran(llana, acciones)
        if (sobran.size > TOPE) return Decision.Cabeza("sobra: " + sobran.joinToString(" "))
        // «run the stopwatch»: no es abrir el reloj, es ponerlo en marcha (visto en el examen)
        if (!ABRIR.containsMatchIn(llana) && acciones.any { it.nombre == "open_app" && RELOJ.containsMatchIn(Comprobador.llano(it.datos["app"].orEmpty())) })
            return Decision.Cabeza("hacer algo en el reloj")
        // «reenvía el mensaje que acabo de mandar», «envía esto a Carlos»: falta un dato que está en la pantalla, no en la orden
        if (REFIERE.containsMatchIn(llana) && acciones.any { a -> Catalogo.imprescindibles[a.nombre].orEmpty().any { d -> a.datos[d].isNullOrBlank() || Catalogo.valoresFijos(a.nombre, d) == null && vacioOSenala(a.datos[d]) } })
            return Decision.Cabeza("se refiere a algo de la pantalla")
        // «elimina el temporizador» no es una foto con temporizador ni «cancela» a secas (23-12): se quita en el Reloj, con el agente.
        // Quitar una alarma sí sabe hacerlo el modelo pequeño
        if (QUITAR_RELOJ.containsMatchIn(llana) && acciones.none { it.nombre == "cancel_alarm" }) return Decision.Cabeza(RELOJ_QUITAR)
        // «apágalo» no es bloquear la pantalla: estas acciones solo valen si la orden dice algo suyo
        if (acciones.any { a -> DISPARA[a.nombre]?.containsMatchIn(llana) == false }) return Decision.Cabeza(SIN_PALABRA)
        // «apaga el internet» no es buscar en internet
        if (acciones.any { it.nombre == "web_search" } && DISPOSITIVO.containsMatchIn(llana)) return Decision.Cabeza(SIN_PALABRA)
        return Decision.Suya
    }

    /** Las palabras de la orden que no son datos de las acciones ni de su vocabulario. */
    fun sobran(llana: String, acciones: List<Accion>): List<String> {
        val datos = acciones.flatMap { a -> a.datos.filterKeys { !it.startsWith("_") }.values.flatMap { palabras(Comprobador.llano(it)) } }.toSet()
        val voc = acciones.flatMap { vocabulario[it.nombre].orEmpty() }.toSet()
        return palabras(llana).filter { it !in datos && it !in voc }
    }

    private fun palabras(llana: String) = llana.split(' ').filter { it.isNotEmpty() && it !in vacias }

    /** Las palabras con que se piden las acciones (no sus datos): lo único que un paquete de mejora deja pasar tal cual. */
    fun palabrasDeOrden(): Set<String> = vocabulario.values.flatten().toSet() + vacias

    private fun esPregunta(orden: String, llana: String) = '?' in orden || '¿' in orden || PREGUNTA.containsMatchIn(llana)

    companion object {
        /** Cuántas palabras pueden sobrar: con 1, el modelo pequeño se queda el 80 % de las órdenes directas y acierta el 93 % de
         *  las que se queda (medido el 18-12 con la v4 sobre el examen de 5.555 órdenes); con 0 baja al 55 %. */
        const val TOPE = 1

        const val RELOJ_QUITAR = "quitar algo del reloj"
        const val SIN_PALABRA = "sin palabra de la acción"
        /** Los motivos de las reglas del 23-12 (los mide ReflejoExamenTest). */
        val MOTIVOS_NUEVOS = setOf(RELOJ_QUITAR, SIN_PALABRA)

        private val QUITAR_RELOJ = Regex(
            "(\\b(cancela|cancelar|cancelalo|cancelala|elimina|eliminar|borra|borrar|quita|quitar|parar|deten|detener|apaga|apagar|stop|cancel|delete|remove|dismiss|turn off|clear)\\b" +
                // «para» también es preposición («para estudiar»): solo como verbo, al principio o pegado a lo que se para
                "|^para\\b|\\bpara (el|la|los|las|ese|esa) )" +
                ".*\\b(temporizador|temporizadores|timer|timers|alarma|alarmas|alarm|alarms|cronometro|stopwatch|cuenta atras|countdown)\\b",
        )
        /** Acciones que solo son suyas si la orden dice alguna de estas palabras. */
        private val DISPARA = mapOf(
            "take_photo" to Regex("\\b(foto|fotos|fotografia|fotografias|fotografiame|camara|selfie|selfi|autofoto|retrato|imagen|imagenes|capta|panoramica|panoramico|rafaga|flash|photo|photos|picture|pictures|pic|pics|camera|snap|snapshot|shot|portrait|panorama|panoramic|burst|groupie|time lapse|timelapse)\\b"),
            "record_video" to Regex("\\b(video|videos|vid|graba|grabar|grabame|grabalo|grabes|grabando|grabacion|record|recording|film|filma|filmar|filming|filmando|camara|camera|clip)\\b"),
            "lock_screen" to Regex("\\b(bloquea|bloquear|bloquealo|bloqueala|bloqueame|bloqueado|bloqueo|lock|locked|pantalla|screen)\\b"),
            "take_screenshot" to Regex("\\b(captura|capturas|pantallazo|screenshot|screenshots|screen|pantalla|capture)\\b"),
            "cancel" to Regex("\\b(cancela|cancelar|cancelalo|cancelala|cancelarlo|olvida|olvidalo|olvidate|dejalo|deja|nada|para|no|stop|cancel|never|nevermind|forget|abort|aborta|basta|igual|nothing|anymore|needed)\\b"),
        )
        /** Verbos de encender, apagar o poner: no son de buscar en internet. */
        private val DISPOSITIVO = Regex("^(apaga|apagar|enciende|encender|activa|activar|desactiva|desactivar|quita|quitar|conecta|desconecta|turn|switch)\\b")

        /** Nunca son del modelo pequeño: charlar, leer la pantalla o trabajar en ella las decide el agente. */
        val NUNCA = setOf("chat", "screen_task", "read_screen")

        /** Acciones de consultar: las únicas que pueden contestar una pregunta sin el agente. */
        val CONSULTA = setOf(
            "show_time", "show_battery", "show_weather", "show_alarms", "show_calendar", "show_list", "whats_playing", "read_messages",
            "read_email", "show_notes", "show_traffic", "find_contact", "find_nearby", "navigate", "web_search", "find_on_screen",
        )

        /** Funciones del reloj que el modelo pequeño toma por apps: abrirlas vale, pedir algo más dentro no. */
        private val RELOJ = Regex("\\b(cronometro|stopwatch|temporizador|timer|alarma|alarmas|alarm|alarms|reloj|clock)\\b")
        private val ABRIR = Regex("\\b(abr[aeiao][a-z]*|open|muestra[a-z]*|ensena[a-z]*|ver|show|ve (a|al)|vete (a|al)|ir (a|al)|entra (en|al|a)|entrar (en|al|a)|go to|launch|lanza|switch to|pull up|bring up|take me to)\\b")
        /** Palabras con que se señala algo que ya está delante («esto», «el último», «otra vez»). Medido el 19-12 sobre el examen de 5.555
         *  órdenes: pasan al agente 24 (0,4 %), casi todas «envía esto a…», «añade esto al calendario». */
        // «to: most recent», «to: el último»: el dato no es un dato, señala algo de la pantalla.
    // Solo en datos libres: «previous» en media_control es un valor de su lista, no un señalamiento.
    private fun vacioOSenala(v: String?) = v.isNullOrBlank() ||
        REFIERE.replace(Comprobador.llano(v), "").replace(Regex("\\b(the|el|la|los|las|one|message|mensaje|sender|chat|person|persona)\\b"), "").isBlank()

    private val REFIERE = Regex("\\b(este|esta|estos|estas|ese|esa|esos|esas|eso|esto|aquel|aquella|this|that|these|those|ultimo|ultima|last|latest|most recent|mas reciente|previous|anterior|acabo de|just sent|resend|reenvia|reenviar|reenviale|repite|repeat|again|otra vez|de nuevo)\\b")
        private val PREGUNTA = Regex("^(que|cual|cuales|cuanto|cuanta|cuantos|cuantas|cuando|donde|quien|quienes|como|hay|tengo|is|are|do|does|did|what|whats|which|how|when|where|who|have|has|can you|could you)\\b")
        private val INTERNET = Regex("\\b(internet|google|web|navegador|online|en la red|busca(r)? en (la )?red|search the web|look (it )?up)\\b")

        fun lee(json: String): Reflejo {
            val o = JSONObject(json)
            val v = o.getJSONArray("vacias").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
            val acc = o.getJSONObject("acciones")
            val mapa = acc.keys().asSequence().associateWith { k -> acc.getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } }
            return Reflejo(mapa, v)
        }
    }
}
