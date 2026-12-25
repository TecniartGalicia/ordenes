package com.argalla.ordenes.nucleo

/** Una app que se puede abrir: el nombre que enseña el teléfono y su paquete. */
data class AppInstalada(val nombre: String, val paquete: String)

/**
 * Qué app es la que se ha dicho. Dos apps pueden llamarse igual (en el examen, el «Calendar» de Google y el de Simple Calendar
 * Pro): el nombre que ve el modelo lleva entonces una pista del paquete, y al elegir cuentan también las palabras del paquete.
 */
object Apps {
    private val comunes = setOf("com", "org", "net", "io", "de", "app", "apps", "android", "google", "mobile", "en", "es", "the")

    private fun palabras(s: String) = Comprobador.llano(s).split(' ').filter { it.isNotEmpty() }
    private fun trozosPaquete(p: String) = p.lowercase().split('.', '_').filter { it.length > 1 && it !in comunes }

    /** Los nombres para el modelo: si dos apps se llaman igual, cada una lleva entre paréntesis las palabras de su paquete. */
    fun nombres(apps: List<AppInstalada>): List<String> {
        val repetidos = apps.groupBy { Comprobador.llano(it.nombre) }.filterValues { l -> l.map { it.paquete }.distinct().size > 1 }.keys
        return apps.map { a ->
            if (Comprobador.llano(a.nombre) in repetidos) "${a.nombre} (${trozosPaquete(a.paquete).joinToString(" ")})" else a.nombre
        }.distinct().sorted()
    }

    private val relleno = setOf("el", "la", "los", "las", "the", "app", "apps", "aplicacion", "aplicaciones", "de", "del", "of", "mi", "my")

    /**
     * La app que más se parece a lo dicho, o null si ninguna encaja o si dos apps distintas encajan igual de bien («el banco» con dos
     * bancos: mejor que el modelo precise que abrir uno al azar). Con [prefijo] vale también el principio del nombre («mark» → Markor);
     * quien llama lo prueba después de los nombres corrientes («photos» es la galería, no «Photoshop Express»).
     */
    fun elige(dicho: String, apps: List<AppInstalada>, prefijo: Boolean = true): AppInstalada? {
        // «Calendar (calendar)»: el nombre que le dimos al modelo, con la pista del paquete; esa pista decide sola
        Regex("^(.*)\\(([^)]*)\\)?\\s*$").find(dicho.trim())?.let { m ->
            val nombre = Comprobador.llano(m.groupValues[1])
            val pista = m.groupValues[2].split(' ').filter { it.isNotEmpty() }
            apps.filter { Comprobador.llano(it.nombre) == nombre && trozosPaquete(it.paquete) == pista }.singleOrNull()?.let { return it }
        }
        val todas = palabras(dicho)
        val q = todas.filter { it !in relleno }.ifEmpty { todas }
        if (q.isEmpty()) return null
        val junto = q.joinToString("")
        var mejor: AppInstalada? = null
        var nota = Int.MIN_VALUE
        var empate = false
        for (a in apps) {
            val n = palabras(a.nombre)
            if (n.isEmpty()) continue
            val p = trozosPaquete(a.paquete)
            val exacto = n.joinToString("") == junto
            val dichoEnNombre = q.all { it in n }
            val nombreEnDicho = n.all { it in q }
            val empieza = prefijo && junto.length > 3 && n.joinToString("").startsWith(junto)
            if (!exacto && !dichoEnNombre && !(nombreEnDicho && n.joinToString("").length > 3) && !empieza) continue
            // palabras de lo dicho que están en el nombre o en el paquete («simple» en «simplemobiletools»)
            val cubre = q.count { w -> w in n || p.any { it == w || (w.length >= 4 && it.startsWith(w)) || (it.length >= 4 && w.startsWith(it)) } }
            val puntos = (if (exacto) 1000 else 0) + cubre * 10 + (if (dichoEnNombre) 5 else 0) - n.size
            if (puntos > nota) { nota = puntos; mejor = a; empate = false }
            else if (puntos == nota && a.paquete != mejor?.paquete) empate = true
        }
        return if (empate) null else mejor
    }
}
