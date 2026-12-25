package com.argalla.ordenes.nucleo

/**
 * Frases fijas que se resuelven sin modelo (plan de conversación, B2): encender o apagar un ajuste por su nombre corriente («apaga el
 * internet») y los datos del propio teléfono («¿qué versión de Android tengo?»). El modelo pequeño las confundía con búsquedas; el
 * agente tardaba medio minuto en recorrer Ajustes. Lo que sale de aquí pasa por Guardia como todo.
 */
object Atajos {
    private const val ENCIENDE = "enciende|encender|activa|activar|pon|conecta|conectar|turn on|switch on|enable"
    private const val APAGA = "apaga|apagar|desactiva|desactivar|quita|quitar|desconecta|desconectar|corta|turn off|switch off|disable"

    /** El ajuste y cómo se le llama. «Internet» son los datos: el panel que se abre enseña también el wifi. */
    private val ajustes = listOf(
        "mobile_data" to "(el |los |the )?(internet|datos( moviles)?|datos del movil|mobile data|data)",
        "wifi" to "(el |la |the )?(wifi|wi fi)",
        "bluetooth" to "(el |the )?bluetooth",
        "airplane_mode" to "(el |the )?(modo avion|airplane mode|flight mode)",
        "location" to "(la |the )?(ubicacion|localizacion|gps|location)",
        "do_not_disturb" to "(el )?(modo )?(no molestar|do not disturb)",
        "flashlight" to "(la |the )?(linterna|flashlight|torch)",
    )
    private const val CORTESIA = "(oye |por favor )?"

    // ancladas a lo que de verdad pregunta por el teléfono: «¿tengo algún espacio libre mañana?» es de la agenda, «qué android me compro» no
    private val android = Regex("\\b(version de android|que android (tengo|llevo|es este)|what android version|android version (do i have|is this)|which android|version del sistema|version de software)\\b")
    private val modelo = Regex("\\b(que (movil|telefono|modelo) (tengo|es este)$|modelo de(l)? (mi )?(movil|telefono)|what (phone|model) (is this|do i have)|phone model)")
    private val espacio = Regex("\\b(cuanto (espacio|almacenamiento) (me queda|queda|tengo|hay|libre)|(espacio|almacenamiento) (libre|disponible) (en el|del|en mi) (movil|telefono)|how much (storage|space) (is left|do i have|left)|free (space|storage) on (my|the) phone|storage left)\\b")

    fun de(orden: String): List<Accion>? {
        val o = Comprobador.llano(orden)
        for ((ajuste, nombre) in ajustes) {
            Regex("^$CORTESIA($ENCIENDE|$APAGA) $nombre( por favor)?$").matchEntire(o)?.let { m ->
                return listOf(Accion("toggle", mapOf("setting" to ajuste, "state" to if (Regex("^$CORTESIA($ENCIENDE)\\b").containsMatchIn(m.value)) "on" else "off")))
            }
            Regex("^(turn|switch) $nombre (on|off)$").matchEntire(o)?.let { m -> return listOf(Accion("toggle", mapOf("setting" to ajuste, "state" to m.groupValues.last()))) }
        }
        val que = when {
            android.containsMatchIn(o) -> "android"
            modelo.containsMatchIn(o) -> "model"
            espacio.containsMatchIn(o) -> "storage"
            else -> return null
        }
        return listOf(Accion("phone_info", mapOf("what" to que)))
    }
}
