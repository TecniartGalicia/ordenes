package com.argalla.ordenes.nucleo

/** Cuándo se sigue escuchando tras contestar, sin repetir el gesto (plan de conversación, E4), y cuándo se acaba la charla. */
object Seguimiento {
    /** Tras estas el teléfono suena, graba, guía o se bloquea: abrir el micrófono oiría otra cosa o estorbaría. */
    private val sinSeguir = setOf("play_media", "media_control", "make_call", "take_photo", "record_video", "navigate", "lock_screen", "cancel")

    /** [hechas]: lo que ha salido bien de la orden. Si no salió nada, lo oído podía ser ruido: no se encadena otra escucha. */
    fun vale(hechas: List<Accion>) = hechas.isNotEmpty() && hechas.none { it.nombre in sinSeguir }

    private val adios = Regex(
        "((muchas |mil )?gracias|(no )?nada mas( (muchas )?gracias)?|ya esta( (muchas )?gracias)?|(no )?eso es todo( (muchas )?gracias)?|adios|hasta luego|no gracias|" +
            "thanks|thank you|that s all( (thanks|thank you))?|nothing else( (thanks|thank you))?|no thanks|bye|goodbye)",
    )
    fun despide(texto: String) = adios.matches(Comprobador.llano(texto))
}
