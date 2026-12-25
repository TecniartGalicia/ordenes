package com.argalla.ordenes.nucleo

/**
 * Una orden que salió mal: lo que se [dicho], lo que la app [hizo], lo que se [queria] (vacío si no se llegó a decir) y lo que
 * estuvo [bien] al corregirla. Se apunta en la memoria del teléfono; no sale de él si su dueño no la comparte.
 */
data class Fallo(val dicho: String, val hizo: List<Accion>, val queria: String, val bien: List<Accion>)

/** El paquete de mejora: los fallos apuntados, sin nombres ni números, en un texto que el dueño revisa y comparte él. */
object Paquete {
    // los datos de una acción que nombran a una persona, y los que llevan lo que se le escribe
    private val PERSONA = setOf("to", "contact", "from", "name")
    private val TEXTO = setOf("text", "body")
    // valores de una lista cerrada («on», «up», «wifi»): no dicen nada de nadie
    private val TAL_CUAL = setOf("action", "direction", "camera", "setting", "state", "where", "what")
    private val correo = Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+")
    private val telefono = Regex("\\+?\\d[\\d ().-]{5,}\\d")
    private val marca = Regex("\\{(?:persona|texto|numero|sitio|correo|dato)\\}")
    // «10», «50%», «7:30»: cantidades y horas de una orden
    private val corto = Regex("\\d{1,3}%?|\\d{1,2}[:.h]\\d{2}")
    private val blanco = Regex("\\s+")

    /**
     * [f] sin nada que identifique a nadie. De las frases y de los datos libres (un título, una búsqueda, una etiqueta) solo pasan
     * las palabras de [conocidas] —las de pedir cosas, que la app trae de fábrica— y las cantidades cortas; cualquier otra palabra
     * sale como «{dato}». La persona, el texto del mensaje, el número y el sitio de las acciones salen con su marca. Así no hace
     * falta acertar qué es un nombre: lo que no es vocabulario de órdenes, no sale.
     */
    fun anonimo(f: Fallo, conocidas: Set<String>): Fallo {
        // lo que las acciones dicen que es persona, texto o sitio se marca también en las frases, que es lo que sirve para entrenar
        val marcas = LinkedHashMap<String, String>()
        for (a in f.hizo + f.bien) for ((k, v) in a.datos) if (v.trim().length >= 3) when (k) {
            in PERSONA -> marcas[v.trim()] = "{persona}"
            in TEXTO -> marcas[v.trim()] = "{texto}"
            "place" -> marcas[v.trim()] = "{sitio}"
        }
        val cambios = marcas.entries.sortedByDescending { it.key.length }
            .map { (de, a) -> Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(de) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE) to a }
        fun palabra(p: String): String {
            if (marca.containsMatchIn(p)) return p
            val nucleo = p.trim { !it.isLetterOrDigit() && it != '%' }
            if (nucleo.isEmpty() || corto.matches(nucleo)) return p
            if (nucleo.any { it.isDigit() }) return if (nucleo.all { it.isDigit() }) "{numero}" else "{dato}"
            val llana = Comprobador.llano(nucleo)
            return if (llana.isNotEmpty() && llana.split(' ').all { it in conocidas }) p else "{dato}"
        }
        fun limpio(s: String): String {
            var t = s
            for ((de, a) in cambios) t = de.replace(t) { a }
            t = telefono.replace(correo.replace(t) { "{correo}" }) { "{numero}" }
            val salida = ArrayList<String>()
            for (p in t.split(blanco)) if (p.isNotEmpty()) palabra(p).let { q -> if (q != "{dato}" || salida.lastOrNull() != "{dato}") salida += q }
            return salida.joinToString(" ")
        }
        fun limpias(l: List<Accion>) = l.map { a ->
            Accion(a.nombre, a.datos.filterKeys { !it.startsWith("_") }.mapValues { (k, v) ->
                when {
                    v.isBlank() || k in TAL_CUAL -> v
                    k in PERSONA -> "{persona}"
                    k in TEXTO -> "{texto}"
                    k == "number" -> "{numero}"
                    k == "place" -> "{sitio}"
                    else -> limpio(v)
                }
            })
        }
        return Fallo(limpio(f.dicho), limpias(f.hizo), limpio(f.queria), limpias(f.bien))
    }

    /** El paquete: una línea de cabecera y una línea JSON por fallo, ya sin nombres. Es exactamente lo que se enseña antes de compartir. */
    fun texto(fallos: List<Fallo>, conocidas: Set<String>, version: String): String {
        fun acciones(l: List<Accion>) = org.json.JSONArray().apply {
            l.forEach { a -> put(org.json.JSONArray().put(a.nombre).put(org.json.JSONObject().apply { a.datos.forEach { (k, v) -> put(k, v) } })) }
        }
        return buildString {
            append("# Órdenes ").append(version).append(" · paquete de mejora · ").append(fallos.size).append(if (fallos.size == 1) " fallo\n" else " fallos\n")
            for (f in fallos.map { anonimo(it, conocidas) })
                append(org.json.JSONObject().put("dicho", f.dicho).put("hizo", acciones(f.hizo)).put("queria", f.queria).put("bien", acciones(f.bien)).toString()).append('\n')
        }
    }
}
