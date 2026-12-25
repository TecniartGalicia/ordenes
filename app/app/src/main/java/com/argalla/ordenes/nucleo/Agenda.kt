package com.argalla.ordenes.nucleo

/**
 * Qué contactos encajan con un nombre dicho y en qué orden se ofrecen (plan de conversación, C4). Quien se llama exactamente así va
 * solo; si no, los que llevan lo dicho como palabras seguidas y los de apodo («Jime» para «Jimena»), con los favoritos primero.
 */
object Agenda {
    private val delante = Regex("^(a|al|el|la|mi|my|the|para|to) ")

    fun <T> encaja(dicho: String, todas: List<T>, nombre: (T) -> String, favorito: (T) -> Boolean): List<T> {
        val q = delante.replace(Comprobador.llano(dicho), "")
        if (q.isEmpty()) return emptyList()
        val con = todas.map { it to Comprobador.llano(nombre(it)) }
        con.filter { it.second == q }.takeIf { it.isNotEmpty() }?.let { l -> return l.sortedByDescending { favorito(it.first) }.map { it.first } }
        val unaPalabra = ' ' !in q
        // 0: tiene lo dicho como palabras; 1: una palabra suya (de 3 letras o más) es el principio de lo dicho, un apodo
        fun tipo(n: String): Int? = when {
            " $n ".contains(" $q ") -> 0
            unaPalabra && n.split(' ').any { it.length >= 3 && it != q && q.startsWith(it) } -> 1
            else -> null
        }
        return con.mapNotNull { (c, n) -> tipo(n)?.let { c to it } }
            .sortedWith(compareBy({ !favorito(it.first) }, { it.second }))
            .map { it.first }
    }
}
