package com.argalla.ordenes.nucleo

/**
 * ¿Sale de verdad de la pantalla lo que contesta el agente? Idea de codai-phone (Apache-2.0): una respuesta tiene que compartir
 * algún dato con lo que se vio. Aquí solo se juzgan los datos (números y nombres propios): «Sí, está activado» no tiene ninguno y
 * no se juzga; «Tienes 7 tareas» sí, y si el 7 no salió en ninguna pantalla vista, se le avisa al agente una vez.
 */
object Ancla {
    /** Las palabras de un texto que pueden ser un dato: números y palabras de tres letras o más, sin tildes. */
    fun palabras(t: String): Set<String> = Comprobador.llano(t).split(' ').filter { it.length >= 3 || it.any(Char::isDigit) }.toSet()

    /** Los datos de una respuesta: palabras con cifras y palabras con mayúscula que no empiezan una frase. */
    fun valores(respuesta: String): List<String> {
        val v = ArrayList<String>()
        var inicio = true
        for (m in Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}.,:'’-]*|[.!?¿¡]").findAll(respuesta)) {
            if (m.value in setOf(".", "!", "?", "¿", "¡")) { inicio = true; continue }
            // «Sí.» se lee como una palabra con el punto pegado: también cierra la frase
            val fin = m.value.last() in ".!?"
            val w = m.value.trimEnd('.', ',', ':')
            if (w.isNotEmpty() && (w.any(Char::isDigit) || (!inicio && w.first().isUpperCase()))) v += w
            inicio = fin
        }
        return v
    }

    /** Sin datos no se juzga. Con datos, basta con que uno salga entero en alguna pantalla vista. */
    fun anclada(respuesta: String, vistas: Set<String>): Boolean {
        val v = valores(respuesta)
        return v.isEmpty() || v.any { d -> Comprobador.llano(d).split(' ').filter { it.isNotEmpty() }.all { it in vistas } }
    }
}
