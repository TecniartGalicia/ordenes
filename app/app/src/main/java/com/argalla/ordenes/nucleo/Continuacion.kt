package com.argalla.ordenes.nucleo

/**
 * ¿La frase sigue a lo anterior y no se entiende sola? «ábrelas», «apágalo», «sí», «el contacto es Jime», «me refiero a la cuenta
 * que acaba en 12-34» (plan de conversación, A2). Solo mira la forma de la frase; si de verdad hay algo antes lo decide quien la usa.
 * Ante la duda dice que no: una orden completa no tiene que pasar por el reformulador.
 */
object Continuacion {
    /** Verbo con el pronombre pegado: «ábrelas» (abre+las), «mándaselo» (manda+se+lo), «contéstale» (contesta+le). */
    private val pegado = Regex(
        "^(abre|apaga|enciende|activa|desactiva|cancela|quita|borra|elimina|para|deten|pon|manda|envia|reenvia|lee|cierra|repite|contesta|" +
            "responde|busca|llama|guarda|ensena|muestra|da|di|haz|sube|baja|mira|comprueba|revisa|escribe|pasa|copia|comparte|sigue)" +
            "(me|te|se|nos)?(lo|la|los|las|le|les)$",
    )
    private val ingles = Regex(
        "^((turn|switch) (it|them|that|this) (on|off)|(open|cancel|delete|remove|stop|send|read|close|play|call|reply to|show|forward|share|do|repeat|try)" +
            " (it|them|that|this|that one|this one|those|these)( again)?)$",
    )
    private val respuestas = setOf("si", "no", "vale", "ok", "okay", "claro", "venga", "de acuerdo", "hazlo", "adelante", "yes", "yeah", "yep", "nope", "sure")
    private val arranque = Regex(
        "^(me refiero|me referia|quiero decir|queria decir|o sea|el contacto es|la persona es|y ahora|y tambien|y luego|y despues|y ademas|" +
            "tambien|otra vez|de nuevo|lo mismo|igual pero|mejor|pero (en|con|a|al|para|por)|i mean|i meant|and (now|also|then)|also|again|" +
            "the same|same|but (in|with|to|for|on))\\b",
    )
    /** «abre la que acaba en…», «lee el de Pedro», «borra las de ayer»: el objeto es algo que ya se nombró. */
    private val relativo = Regex("^[a-z]+ (el|la|los|las) (que|de|del)\\b")
    private val articulo = setOf("el", "la", "los", "las", "un", "una")

    fun es(orden: String): Boolean {
        val o = Comprobador.llano(orden)
        if (o.isEmpty()) return false
        if (o in respuestas || ingles.matches(o) || arranque.containsMatchIn(o) || relativo.containsMatchIn(o)) return true
        val w = o.split(' ')
        val m = pegado.matchEntire(w[0]) ?: return false
        val resto = w.drop(1)
        return when (m.groupValues[3]) {
            // «dile a Pedro que…», «dale al botón»: el «le» ya lleva su a quién; «súbele el volumen», «ponle música»: lleva su objeto.
            // Sigue a lo anterior si no lleva nada más o solo lo que hay que decir («contéstale que sí»)
            "le", "les" -> (resto.isEmpty() || resto[0] == "que") && "a" !in resto && "al" !in resto
            // «ábrelo, el cronómetro»: el objeto viene detrás
            else -> resto.firstOrNull() !in articulo
        }
    }
}
