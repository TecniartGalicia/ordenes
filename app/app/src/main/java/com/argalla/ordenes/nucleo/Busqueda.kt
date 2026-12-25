package com.argalla.ordenes.nucleo

import kotlin.math.abs

/** Lo encontrado en una lista de trozos de texto: en qué trozo empieza y cómo se lee (varias casillas juntas van unidas con « · »). */
data class Encontrado(val desde: Int, val texto: String)

/** Lo que se busca en una pantalla: palabras, cantidades y meses sacados de la orden. */
data class Consulta(val palabras: List<String> = emptyList(), val cantidades: List<Double> = emptyList(), val meses: List<Int> = emptyList()) {
    val vacia get() = palabras.isEmpty() && cantidades.isEmpty() && meses.isEmpty()
}

/**
 * Buscar en lo que hay escrito en una pantalla sin preguntar a ningún modelo: vale en cualquier teléfono y no inventa.
 * «busca si hay un movimiento de 50 euros de Mercadona en noviembre» → palabra «mercadona», cantidad 50, mes 11.
 */
object Busqueda {
    /** Palabras que no dicen qué se busca: el verbo, los artículos, «aquí»… */
    private val vacias = (
        "a al algo algun alguna algunas alguno algunos aparece aqui busca buscame buscar comprueba con cual cuando de del dime donde el en encuentra encuentrame " +
            "es esa ese eso esta estan este esto ha hay he la las le lo localiza los me mi mira mis o para pantalla por pone ponga que sale salga se si sigue " +
            "son su tal tengo tiene un una uno unas unos y ya mas otro otra hubo habia fue sea tipo valor igual cerca favor porfa oye lista " +
            "about all an and any are called can check do does find for from have here i if in is it list look me my named of on or page please screen search " +
            "see show something tell that the there this to whether where with you says say named no ni llamado llamada existe exista not " +
            "envio envie mando mande escribio escribi mandaron enviaron sobre acerca at by about sent wrote from desde ultima vez " +
            "han has ver veo ultimo ultima ultimos ultimas hoy ayer palabra texto one ones last today yesterday word text been was were did got " +
            "cobrado cobraron cobro pagado pague pago enviado mande recibido llegado llego comprado compre gastado gaste hecho hice puesto dicho " +
            "charged paid sent received bought spent made"
        ).split(' ').toSet()

    /** Dicen de qué clase es lo que se busca, pero casi nunca están escritas en la fila: solo cuentan si no hay nada mejor. */
    private val debiles = (
        "movimiento movimientos cargo cargos pago pagos compra compras ingreso ingresos recibo recibos transferencia transferencias mensaje mensajes correo correos " +
            "email emails pedido pedidos factura facturas articulo articulos producto productos resultado resultados contacto contactos chat chats conversacion " +
            "conversaciones cantidad importe concepto nombre euro euros eur centimo centimos dolar dolares libra libras apunte apuntes operacion operaciones gasto gastos " +
            "movement movements transaction transactions charge charges payment payments purchase purchases message messages mail mails order orders invoice invoices " +
            "item items product products result results amount concept name dollar dollars pound pounds expense expenses entry entries"
        ).split(' ').toSet()

    private val meses: Map<String, Int> = listOf(
        "enero january", "febrero february", "marzo march", "abril april", "mayo may", "junio june", "julio july", "agosto august",
        "septiembre september setiembre", "octubre october", "noviembre november", "diciembre december",
    ).flatMapIndexed { i, l -> l.split(' ').map { it to i + 1 } }.toMap() - "may"

    private val abreviados = listOf("ene jan", "feb", "mar", "abr apr", "may", "jun", "jul", "ago aug", "sep sept set", "oct", "nov", "dic dec").map { it.split(' ') }

    private val numeros: Map<String, Int> = buildMap {
        "cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciseis diecisiete dieciocho diecinueve veinte".split(' ').forEachIndexed { i, s -> put(s, i) }
        "veintiuno veintidos veintitres veinticuatro veinticinco veintiseis veintisiete veintiocho veintinueve".split(' ').forEachIndexed { i, s -> put(s, 21 + i) }
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(' ').forEachIndexed { i, s -> put(s, i) }
        listOf("treinta thirty", "cuarenta forty", "cincuenta fifty", "sesenta sixty", "setenta seventy", "ochenta eighty", "noventa ninety").forEachIndexed { i, l -> l.split(' ').forEach { put(it, 30 + 10 * i) } }
        put("cien", 100); put("ciento", 100); put("hundred", 100); put("mil", 1000); put("thousand", 1000)
        "doscientos trescientos cuatrocientos quinientos seiscientos setecientos ochocientos novecientos".split(' ').forEachIndexed { i, s -> put(s, 200 + 100 * i) }
        remove("uno"); remove("one") // «uno de Mercadona» no es la cantidad 1
    }

    // las expresiones se compilan una vez: se usan sobre miles de trozos en cada búsqueda
    private val milesConComa = Regex("\\d{1,3}(,\\d{3})+")
    private val milesConPunto = Regex("\\d{1,3}(\\.\\d{3})+")
    private val maySuelto = Regex("^may( \\d{4})?$")
    private val importe = Regex("[€$£]|\\b(eur|usd|gbp)\\b|(?<![\\d])[+−-]\\s?\\d|\\d[.,]\\d{2}(?!\\d)", RegexOption.IGNORE_CASE)
    private val importeEntero = Regex("[+−-]?\\s?\\d+[.,]\\d{2}\\s?[€$£]?")
    private val fechaNumerica: List<Regex> = (1..12).map { m -> Regex("(?<![\\d.,])\\d{1,2}[/-]0?$m(?!\\d)|(?<!\\d)\\d{1,2}\\.0?$m\\.\\d{2,4}|(?<!\\d)\\d{4}-0?$m-\\d{1,2}") }
    private val fechaDeFila: List<Regex> = (1..12).map { m -> Regex("(?<![\\d.,])\\d{1,2}[/-]0?$m(?![\\d])(?![.,]\\d)|(?<!\\d)\\d{1,2}\\.0?$m\\.\\d{2,4}|(?<!\\d)\\d{4}-0?$m-\\d{1,2}") }
    private val mesConDia: List<Regex> by lazy {
        (1..12).map { m ->
            val n = (meses.filter { it.value == m }.keys + abreviados[m - 1]).joinToString("|")
            Regex("(?<![a-z0-9])\\d{1,2} (de )?($n)(?![a-z])|(?<![a-z])($n) \\d{1,2}(?![0-9])")
        }
    }

    private val cifra = Regex("(?<![\\d:.,])(?:\\d{1,3}(?:[.\\s]\\d{3})+(?:,\\d{1,2})?|\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)(?![\\d:])(?!\\.\\d)")

    /**
     * Fechas y horas, que no son cantidades: «03/12/2026», «3/12», «03.11.2026», «03-11-2026», «2026-11-03», «12:50».
     * Se quitan antes de buscar cantidades. «10,99/mes» o «12,50-13,00» no son fechas: no se quitan.
     */
    private val fechaUHora = Regex("(?<![\\d.,])(?:\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{1,2}/\\d{1,2}(?![\\d.,])|\\d{1,2}\\.\\d{1,2}\\.\\d{2,4}|\\d{1,2}:\\d{2}(?::\\d{2})?)(?![\\d])")

    /** Las cantidades escritas en un texto. «1.250» puede ser mil doscientos cincuenta o uno coma veinticinco: se dan las dos. */
    fun cantidades(texto: String): List<Double> = cifra.findAll(fechaUHora.replace(texto, " ")).flatMap { m ->
        val t = m.value.replace(" ", "").replace(" ", "")
        val punto = t.lastIndexOf('.')
        val coma = t.lastIndexOf(',')
        when {
            punto >= 0 && coma >= 0 -> listOf(if (coma > punto) t.replace(".", "").replace(',', '.') else t.replace(",", ""))
            coma >= 0 -> if (milesConComa.matches(t)) listOf(t.replace(",", "")) else listOf(t.replace(',', '.'))
            punto >= 0 -> if (milesConPunto.matches(t)) listOf(t.replace(".", ""), t) else listOf(t)
            else -> listOf(t)
        }.mapNotNull { it.toDoubleOrNull() }
    }.toList()

    fun consulta(orden: String): Consulta {
        val llano = Comprobador.llano(orden)
        val cant = ArrayList<Double>(cantidades(orden))
        val mes = ArrayList<Int>()
        val fuertes = ArrayList<String>()
        val flojas = ArrayList<String>()
        val trozos = llano.split(' ').filter { it.isNotEmpty() }
        var i = 0
        while (i < trozos.size) {
            val w = trozos[i]
            val n = numeros[w]
            when {
                w.all(Char::isDigit) -> Unit // ya contada como cantidad
                meses[w] != null -> mes += meses.getValue(w)
                // «cincuenta», «treinta y cinco», «ciento veinte»
                // «cincuenta», «treinta y cinco», «dos mil quinientos», «two thousand five hundred», «tres con cincuenta»
                n != null -> {
                    var miles = 0
                    var resto = 0
                    var j = i
                    var ultimo = i
                    while (j < trozos.size) {
                        val t = trozos[j]
                        if ((t == "y" || t == "and") && j > i && trozos.getOrNull(j + 1)?.let { numeros[it] } != null) { j++; continue }
                        val v = numeros[t] ?: break
                        when {
                            v == 1000 -> { miles += maxOf(1, resto) * 1000; resto = 0 }
                            t == "hundred" -> resto = maxOf(1, resto) * 100
                            else -> resto += v
                        }
                        ultimo = j; j++
                    }
                    var valor = (miles + resto).toDouble()
                    val centimos = trozos.getOrNull(ultimo + 2)?.let { numeros[it] }
                    if (trozos.getOrNull(ultimo + 1) in setOf("con", "coma", "point") && centimos != null && centimos in 0..99) {
                        valor += if (centimos >= 10 || trozos[ultimo + 1] == "con") centimos / 100.0 else centimos / 10.0
                        ultimo += 2
                    }
                    cant += valor; i = ultimo
                }
                w in vacias -> Unit
                w in debiles -> flojas += w
                w.length >= 2 -> fuertes += w
            }
            i++
        }
        val palabras = if (fuertes.isEmpty() && cant.isEmpty() && mes.isEmpty()) flojas else fuertes
        return Consulta(palabras.distinct(), cant.distinct(), mes.distinct())
    }

    private fun tieneMes(llano: String, crudo: String, mes: Int): Boolean {
        val palabras = llano.split(' ')
        if (meses.any { it.value == mes && it.key in palabras }) return true
        // «May» suelto es un rótulo de mes en inglés («May», «May 2026»); en medio de una frase es «puede»
        if (mes == 5 && maySuelto.matches(llano.trim())) return true
        // abreviado, solo pegado a un número («3 nov», «nov 3»): «mar» también es martes y «ago» es «hace» en inglés
        val abr = abreviados[mes - 1]
        if (palabras.indices.any { k -> palabras[k] in abr && (palabras.getOrNull(k - 1)?.toIntOrNull() != null || palabras.getOrNull(k + 1)?.toIntOrNull() != null) }) return true
        // 03/11/2026, 3-11, 03.11.2026, 2026-11-03; no «12.11 €»
        return fechaNumerica[mes - 1].containsMatchIn(crudo)
    }

    /**
     * Lo que casa con [c] en [textos], que van en el orden en que están escritos en pantalla, sin lo que ya se dijo ([dichos], en forma
     * llana). Primero cada trozo por separado (una fila tocable trae ya todo su texto); si ninguno casa solo, trozos seguidos, porque
     * en muchas listas el concepto, la fecha y el importe son casillas sueltas. Si alguno casa solo, la lista va por filas: aunque
     * ya se hayan dicho todos, no se juntan casillas (saldrían mezclas de dos filas). El rótulo de fecha de una fila es el último que
     * nombra un mes en los seis trozos anteriores.
     */
    fun encuentra(c: Consulta, textos: List<String>, dichos: Set<Int> = emptySet()): List<Encontrado> {
        if (c.vacia) return emptyList()
        // el rótulo de fecha más cercano hacia atrás (hasta 60 trozos). Si antes aparece una casilla que es solo un importe, la lista va
        // en casillas sueltas y esa fecha era de la fila de arriba: no vale
        fun antes(i: Int): String {
            if (c.meses.isEmpty()) return ""
            for (k in i - 1 downTo maxOf(0, i - 60)) {
                val t = textos[k]
                if (soloImporte(t)) return ""
                if (esRotulo(t)) return t
            }
            return ""
        }
        // lo ya dicho va por posición en esta lectura: dos filas iguales son dos cosas (el mismo cargo dos meses)
        fun nuevo(i: Int) = i !in dichos
        val solas = textos.indices.filter { i -> casa(c, textos[i], antes(i)) && toca(c, textos[i]) }
        if (solas.isNotEmpty()) return solas.filter(::nuevo).map { Encontrado(it, textos[it]) }
        val juntas = ArrayList<Encontrado>()
        var libre = 0
        // en casillas sueltas, ¿el importe cierra la fila (concepto, fecha, importe) o la abre (importe, concepto)? Lo dice el primero que aparece
        val primero = textos.indexOfFirst(::soloImporte)
        val importeCierra = primero != 0
        for (i in textos.indices) {
            if (i < libre || (!toca(c, textos[i]) && c.meses.isEmpty())) continue
            for (n in 2..4) {
                if (i + n > textos.size) break
                val trozo = textos.subList(i, i + n)
                // cada fila lleva un importe: si se juntan dos, son dos filas mezcladas. Lo mismo con dos fechas
                if (trozo.count(::llevaImporte) > 1 || trozo.count { fechaPropia(it).isNotEmpty() } > 1) break
                // un importe suelto cierra (o abre) una fila: en medio de lo juntado, o en el lado que no le toca, es que se ha pasado a otra
                if (trozo.subList(1, trozo.size - 1).any(::soloImporte)) break
                if (if (importeCierra) soloImporte(trozo.first()) else soloImporte(trozo.last())) break
                val junto = trozo.joinToString(" · ")
                if (junto.length <= 240 && trozo.all { it.length <= 120 } && casa(c, junto, antes(i))) {
                    if (nuevo(i)) juntas += Encontrado(i, junto)
                    libre = i + n; break
                }
            }
        }
        return juntas
    }

    /** ¿Nombra este texto algún mes? */
    fun nombraMes(texto: String): Boolean = Comprobador.llano(texto).let { l -> (1..12).any { tieneMes(l, texto, it) } }

    /** ¿Lleva un importe? Con símbolo de moneda, con signo o con céntimos: un día («24 nov») o un año no lo son. */
    fun llevaImporte(texto: String): Boolean =
        importe.containsMatchIn(fechaUHora.replace(texto, " "))

    /** Una casilla que es solo un importe («-50,00 €»): sin letras más allá de la moneda. */
    private fun soloImporte(t: String) = llevaImporte(t) && Comprobador.llano(t).split(' ').none { w -> w.any(Char::isLetter) && w !in setOf("eur", "usd", "gbp") }

    /** Un rótulo de fecha («Noviembre 2026», «Miércoles, 25 de noviembre de 2026», «Hoy, 3 nov»): nombra un mes y no lleva importe. */
    fun esRotulo(texto: String): Boolean = texto.length <= 60 && !llevaImporte(texto) && nombraMes(texto)

    /**
     * Los meses de la fecha que trae la propia fila: una fecha con números («30/11/2026») o un mes pegado a un día («24 nov», «3 de
     * noviembre», «Nov 3»). Un mes suelto en el concepto («Bar Mayo», «Restaurante Abril») no es la fecha de la fila.
     */
    private fun fechaPropia(texto: String): Set<Int> {
        val sinImportes = texto.replace(importeEntero, " ")
        val l = Comprobador.llano(sinImportes)
        return (1..12).filter { m ->
            mesConDia[m - 1].containsMatchIn(l) || fechaDeFila[m - 1].containsMatchIn(texto)
        }.toSet()
    }

    /** Las palabras cortas («ing») tienen que estar enteras; las largas valen como principio («mercadona» en «mercadonas»). */
    private fun esta(palabras: List<String>, p: String) = palabras.any { if (p.length <= 3) it == p else it.startsWith(p) }

    /** ¿Esta fila es lo que se busca? [cerca] es lo que hay escrito justo antes (la fecha suele ir en un rótulo aparte). */
    fun casa(c: Consulta, fila: String, cerca: String = ""): Boolean {
        if (c.vacia) return false
        val llano = Comprobador.llano(fila)
        val palabras = llano.split(' ')
        if (!c.palabras.all { p -> esta(palabras, p) }) return false
        if (c.cantidades.isNotEmpty()) {
            val l = cantidades(fila)
            if (!c.cantidades.all { q -> l.any { abs(abs(it) - q) < 0.005 } }) return false
        }
        // si la fila trae su propia fecha, manda esa; si no, vale el mes que nombre ella o el del rótulo de arriba
        val propia = fechaPropia(fila)
        if (propia.isNotEmpty()) return c.meses.all { it in propia }
        return c.meses.all { m -> tieneMes(llano, fila, m) || tieneMes(Comprobador.llano(cerca), cerca, m) }
    }

    /** ¿Tiene esta fila algo propio de lo que se busca (una palabra o una cantidad), y no solo el mes del rótulo? */
    fun toca(c: Consulta, fila: String): Boolean {
        val palabras = Comprobador.llano(fila).split(' ')
        if (c.palabras.isEmpty() && c.cantidades.isEmpty()) return c.meses.isNotEmpty()
        return c.palabras.any { p -> esta(palabras, p) } || cantidades(fila).let { l -> c.cantidades.any { q -> l.any { abs(abs(it) - q) < 0.005 } } }
    }
}

/**
 * Con otra app delante, algunas órdenes hablan de lo que se ve y no del teléfono.
 * Todo se mira sobre la orden «llana» (minúsculas, sin tildes ni signos), para que valga igual escrita que dictada.
 */
object Contexto {
    /** Solo si lo dice: «busca YouTube» en la lista de apps es buscar ahí; «busca en YouTube…» no. */
    private val internet = Regex("\\b(internet|online|(en|por|on|in) (google|la web|la red|the web|wikipedia|youtube))\\b")
    /** «Busca…»: con una app delante es buscar en ella, diga lo que diga el modelo pequeño (que no conoce esa orden y la confunde). */
    private val busca = Regex("^(oye )?(por favor )?(busca(r|me)?|encuentra(me)?|encontrar|localiza(r)?|find|search( for)?|look for)\\b")
    /** Preguntas que también pueden ser del teléfono («¿tengo alguna alarma?»): solo si el modelo pequeño no las reconoce. */
    private val pregunta = Regex(
        "^(oye )?(por favor )?(mira si|dime si|comprueba si|(hay|tengo|aparece|sale) (algun|alguna|algo|un|una|el|la)|donde (esta|pone|sale|aparece)|" +
            "is there|are there|do i have|check (if|whether)|where (is|does it say))\\b",
    )
    /** Búsquedas que el modelo pequeño sí conoce y no son de la pantalla: sitios, música, el tiempo… si la orden lo dice. */
    private val fuera = setOf("find_nearby", "navigate", "play_media", "show_weather", "show_traffic", "show_time")
    private val deFuera = Regex("\\b(cerca|cercan[oa]s?|nearby|near|closest|nearest|musica|cancion|canciones|disco|song|songs|music|album|tiempo|weather|lluvia|rain|trafico|traffic|como llegar|ruta|route|mapa|map|maps|hora|time)\\b")
    private val mas = Regex("^(y )?(sigue( buscando)?|busca mas|(hay|tengo) (alguno |alguna |algo )?mas|mas|siguiente|otro|otra|keep (looking|going|searching)|any more|more|next|another)$")
    private val abrelo = Regex("^(abre(lo|la)?|entra|pulsa(lo|la)?|toca(lo|la)?|open( it)?|tap( it)?|go in)( (el|la|the) (primero|primera|segundo|segunda|tercero|tercera|first|second|third)( one)?)?( ese| esa| eso)?$")
    private val aqui = Regex("\\b(aqui|esto|esta pantalla|en (la )?pantalla|here|on (the|this) screen|this (screen|page))\\b")

    /** «¿Puedes ver…?», «¿qué pone?», «léeme esto», «resúmelo», «lo más importante»: es sobre lo que hay en pantalla y lo hace el agente. */
    private val verPantalla = Regex("\\b(puedes ver|que ves|ves (lo|la|el|esto|eso|que|algo)|lo que (tengo|hay|estoy viendo)( abierto| delante| en (la )?pantalla)?$|lo que tengo (abierto|delante|en (la )?pantalla)|que tengo (abierto|en (la )?pantalla)|mas importante|que hay en (la )?(pantalla|ventana)|que pone|que dice|leeme|lee (esto|lo|la pagina|la noticia)|resume|resumen|resumelo|resumeme|lo mas importante|lo principal|de que va|explicame|what do you see|can you see|read (this|it)|summari[sz]e|what does it say)\\b")
    /** Lo que no es nada concreto que buscar: saludos y muletillas. */
    private val relleno = setOf(
        "hola", "que", "a ver", "eh", "oye", "vale", "ok", "gracias", "muchas gracias", "buenos dias", "buenas tardes", "buenas noches", "buenas",
        "si", "no se", "mira", "espera", "nada", "hey", "hi", "hello", "thanks", "thank you", "what", "okay", "hmm", "eh oye",
    )

    /** ¿Habla de lo que hay en pantalla («¿ves lo que tengo abierto?», «léeme esto», «resúmelo»)? */
    fun esVerPantalla(orden: String) = Comprobador.llano(orden).let { verPantalla.containsMatchIn(it) && !internet.containsMatchIn(it) }

    /** ¿Es un saludo o una muletilla, y no una orden? Entonces se contesta, y nada más (ni búsquedas ni eventos). */
    fun esRelleno(orden: String) = Comprobador.llano(orden) in relleno

    /**
     * Lo que hay que buscar en internet en una orden que no lo dice aparte: «busca el país en Google» → «el país»;
     * «búscame recetas de pulpo» → «recetas de pulpo».
     */
    fun queBuscar(orden: String): String = orden.trim()
        .replace(Regex("^(oye,? |por favor,? )?(busca(r|me)?|búsca(me)?|buscame|encuentra(me)?|mira|search( for)?|look up|google|googlea)\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("\\s+(en|por|on|in) (google|internet|la web|la red|the web|wikipedia|youtube)[.?!]*$", RegexOption.IGNORE_CASE), "")
        .trim().ifEmpty { orden.trim() }

    /** Lo que el modelo pequeño contesta cuando la orden no es una de las suyas. */
    private val dudosas = setOf("web_search", "screen_task", "chat", "find_contact")

    /** Cuál de lo encontrado: «ábrelo» = el primero, «abre el segundo» = el segundo. */
    fun cual(orden: String): Int = Comprobador.llano(orden).let { o ->
        when {
            Regex("segund|second").containsMatchIn(o) -> 1
            Regex("tercer|third").containsMatchIn(o) -> 2
            else -> 0
        }
    }

    /**
     * Las acciones que entendió el modelo pequeño, vistas con una app delante.
     * [hayBusqueda]: antes se buscó algo en esta app; [hayHallazgos]: y se encontró.
     * Devuelve las mismas, o una de las de pantalla: `find_on_screen`, `open_found` o `screen_task`.
     */
    fun encamina(orden: String, acciones: List<Accion>, hayBusqueda: Boolean, hayHallazgos: Boolean): List<Accion> {
        if (acciones.size > 1) return acciones
        val o = Comprobador.llano(orden)
        val a = acciones.singleOrNull()
        val suelta = a == null || a.nombre in dudosas
        // si el modelo pensaba buscar en internet, eso queda para cuando en la pantalla no esté
        val web = if (a?.nombre == "web_search" || pregunta.containsMatchIn(o) || busca.containsMatchIn(o)) mapOf("web" to queBuscar(orden)) else emptyMap()
        return when {
            hayBusqueda && mas.matches(o) -> listOf(Accion("find_on_screen", mapOf("more" to "yes")))
            !internet.containsMatchIn(o) && verPantalla.containsMatchIn(o) -> listOf(Accion("screen_task"))
            hayHallazgos && abrelo.matches(o) -> listOf(Accion("open_found"))
            // «busca» a secas también llega aquí: el buscador pregunta qué
            !internet.containsMatchIn(o) && busca.containsMatchIn(o) && !(a?.nombre in fuera && (deFuera.containsMatchIn(o) || a?.get("app") != null)) -> listOf(Accion("find_on_screen", web))
            !internet.containsMatchIn(o) && suelta && pregunta.containsMatchIn(o) && !Busqueda.consulta(orden).vacia -> listOf(Accion("find_on_screen", web))
            a == null || (a.nombre in setOf("web_search", "chat") && aqui.containsMatchIn(o) && !internet.containsMatchIn(o)) -> listOf(Accion("screen_task"))
            else -> acciones
        }
    }
}
