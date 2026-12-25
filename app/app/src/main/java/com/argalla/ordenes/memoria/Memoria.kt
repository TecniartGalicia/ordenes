package com.argalla.ordenes.memoria

import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Comprobador

/** Qué es cada recuerdo. */
enum class Clase { PERSONA, SITIO, CORRECCION, PREFERENCIA, ELECCION, RECORRIDO, HUELLA, RUTINA, HISTORIAL, FALLO }

/**
 * Un recuerdo. [clave] es lo dicho en forma llana («mama», «el gimnasio», «cronometra {0} minutos»);
 * [valor] lo que significa; [ver] cómo se enseña en «Lo que he aprendido».
 */
data class Recuerdo(val id: Long, val clase: Clase, val clave: String, val valor: String, val ver: String, val cuando: Long)

/** Dónde se guardan los recuerdos de cada perfil. El real cifra; el de las pruebas no. */
interface Cofre {
    fun lee(perfil: String): List<Recuerdo>
    fun guarda(perfil: String, todo: List<Recuerdo>)
    fun borra(perfil: String)
}

/** Las memorias de cada perfil (cada voz dada de alta, el dueño y «nadie»). Una por perfil y siempre la misma. */
class Memorias(private val cofre: Cofre, private val reloj: () -> Long = System::currentTimeMillis) {
    private val de = HashMap<String, Memoria>()
    fun de(perfil: String): Memoria = synchronized(de) { de.getOrPut(perfil) { Memoria(cofre, perfil, reloj) } }
}

/**
 * Lo que la app aprende de una persona ([perfil]), dentro del teléfono. Quién habla no es estado de la memoria: lo decide quien
 * la pide (la conversación) eligiendo de qué perfil es (ADR 0002).
 * No es entrenar: es una tabla que se consulta antes de preguntar al modelo o al usuario.
 */
/** Marca de los recorridos guardados con la regla de no aprender un «no he podido». */
private const val RUTA = "r2|"

class Memoria(private val cofre: Cofre, val perfil: String = DUENO, private val reloj: () -> Long = System::currentTimeMillis) {
    private var cache: MutableList<Recuerdo>? = null
    private fun todo(): MutableList<Recuerdo> = cache ?: cofre.lee(perfil).toMutableList().also { l ->
        cache = l
        // recorridos de antes del 19-12: un «no he podido» contaba como hecho y se guardaba; se retiran una vez y se reaprenden
        if (l.removeAll { it.clase == Clase.RECORRIDO && !it.clave.startsWith(RUTA) }) cofre.guarda(perfil, l)
    }
    private fun guarda() = cofre.guarda(perfil, todo())
    private fun nuevoId() = (todo().maxOfOrNull { it.id } ?: 0) + 1

    private fun pon(clase: Clase, clave: String, valor: String, ver: String) {
        val l = todo()
        l.removeAll { it.clase == clase && it.clave == clave }
        l += Recuerdo(nuevoId(), clase, clave, valor, ver, reloj())
        guarda()
    }

    // ---------- palabras propias ----------

    /** «mamá», «a mamá», «mi madre» → la misma clave. */
    fun llave(dicho: String) = Comprobador.llano(dicho).replace(Regex("^(a|al|el|la|los|las|mi|mis|my|the|to) "), "").trim()

    /** Lo que significa una palabra propia, o null si no se ha aprendido. */
    fun palabra(clase: Clase, dicho: String): String? = llave(dicho).takeIf { it.isNotEmpty() }?.let { k -> todo().lastOrNull { it.clase == clase && it.clave == k }?.valor }

    fun aprendePalabra(clase: Clase, dicho: String, valor: String, ver: String) {
        val k = llave(dicho)
        if (k.isNotEmpty() && valor.isNotBlank()) pon(clase, k, valor, ver)
    }

    // ---------- correcciones ----------

    /** Las acciones buenas para esta orden, si alguna vez se corrigió (también con otros números). */
    fun correccion(orden: String): List<Accion>? {
        val dichas = fichas(orden)
        for (r in todo().asReversed()) {
            if (r.clase != Clase.CORRECCION) continue
            val molde = r.clave.split(' ')
            if (molde.size != dichas.size) continue
            val huecos = HashMap<String, String>()
            val encaja = molde.indices.all { i ->
                val m = HUECO.matchEntire(molde[i])
                if (m != null) esNumero(dichas[i]).also { if (it) huecos[m.groupValues[1]] = dichas[i] } else molde[i] == dichas[i]
            }
            if (encaja) return leeAcciones(r.valor).map { a -> Accion(a.nombre, a.datos.mapValues { (_, v) -> HUECO_EN_TEXTO.replace(v) { huecos[it.groupValues[1]] ?: it.value } }) }
        }
        return null
    }

    /**
     * Guarda que [ordenMal] quería decir [acciones]. Los números de la orden se vuelven huecos
     * si también aparecen en los datos: «cronometra cinco minutos» sirve luego para «cronometra diez minutos».
     */
    fun aprendeCorreccion(ordenMal: String, acciones: List<Accion>, ver: String) {
        if (acciones.isEmpty()) return
        val f = fichas(ordenMal)
        if (f.isEmpty()) return
        val huecos = HashMap<String, String>()
        val molde = f.mapIndexed { i, w ->
            if (esNumero(w) && acciones.any { a -> a.datos.values.any { v -> w in fichas(v) } }) "{$i}".also { huecos[w] = "{$i}" } else w
        }
        val datos = acciones.map { a -> Accion(a.nombre, a.datos.mapValues { (_, v) -> fichas(v).joinToString(" ") { huecos[it] ?: it }.takeIf { t -> huecos.keys.any { it in fichas(v) } } ?: v }) }
        pon(Clase.CORRECCION, molde.joinToString(" "), escribeAcciones(datos), ver)
    }

    // ---------- fallos apuntados ----------

    /** Apunta una orden que salió mal, para que su dueño pueda compartirla. El mismo [Fallo.dicho] sustituye al anterior. */
    fun apuntaFallo(f: com.argalla.ordenes.nucleo.Fallo) {
        // los separadores de guardado no pueden venir dentro de una frase
        fun sinControl(s: String) = s.replace(Regex("[\\u001C-\\u001F]"), " ")
        val dicho = sinControl(f.dicho); val queria = sinControl(f.queria)
        val k = Comprobador.llano(dicho)
        if (k.isEmpty()) return
        pon(Clase.FALLO, k, listOf(dicho, queria, escribeAcciones(f.hizo), escribeAcciones(f.bien)).joinToString("\u001C"), if (queria.isBlank()) "«$dicho»" else "«$dicho» → «$queria»")
        // se quedan los 200 últimos
        val l = todo()
        val viejos = l.filter { it.clase == Clase.FALLO }.sortedBy { it.id }.dropLast(200)
        if (viejos.isNotEmpty()) { l.removeAll(viejos.toSet()); guarda() }
    }

    fun fallos(): List<com.argalla.ordenes.nucleo.Fallo> = todo().filter { it.clase == Clase.FALLO }.sortedBy { it.id }.mapNotNull { r ->
        r.valor.split('\u001C').takeIf { it.size == 4 }?.let { com.argalla.ordenes.nucleo.Fallo(it[0], leeAcciones(it[2]), it[1], leeAcciones(it[3])) }
    }

    // ---------- recorridos del agente ----------

    /** Los pasos guardados de una tarea del agente que salió bien, por la orden tal cual (sin generalizar). */
    fun recorrido(orden: String): List<PasoGuardado>? = Comprobador.llano(orden).takeIf { it.isNotEmpty() }?.let { k ->
        todo().lastOrNull { it.clase == Clase.RECORRIDO && it.clave == RUTA + k }?.valor?.let(PasoGuardado::leeTodos)?.takeIf { it.isNotEmpty() }
    }

    fun aprendeRecorrido(orden: String, pasos: List<PasoGuardado>, ver: String) {
        val k = Comprobador.llano(orden)
        if (k.isNotEmpty() && pasos.isNotEmpty()) pon(Clase.RECORRIDO, RUTA + k, PasoGuardado.escribeTodos(pasos), ver)
    }

    /** Un recorrido que ya no sirve (la app cambió) se olvida para no volver a intentarlo. */
    fun olvidaRecorrido(orden: String) { val k = Comprobador.llano(orden); if (todo().removeAll { it.clase == Clase.RECORRIDO && it.clave == RUTA + k }) guarda() }

    // ---------- historial, rutinas y sugerencias ----------

    /** Anota lo hecho (solo lo repetible: nada que vaya a otra persona). Se guardan las 300 últimas. */
    fun anotaHecho(a: Accion, texto: String = "") {
        if (a.nombre !in Habitos.repetibles) return
        val l = todo()
        val ahora = reloj()
        l += Recuerdo(nuevoId(), Clase.HISTORIAL, ahora.toString(), escribeAcciones(listOf(a)), texto, ahora)
        val viejos = l.filter { it.clase == Clase.HISTORIAL }.sortedBy { it.cuando }.dropLast(300)
        l.removeAll(viejos.toSet())
        guarda()
    }

    fun historial(): List<Hecho> = todo().filter { it.clase == Clase.HISTORIAL }.sortedBy { it.cuando }
        .mapNotNull { r -> leeAcciones(r.valor).firstOrNull()?.let { Hecho(it, Habitos.deMilis(r.cuando), r.ver) } }

    fun rutina(dicho: String): List<Accion>? = llave(dicho).takeIf { it.isNotEmpty() }?.let { k -> todo().lastOrNull { it.clase == Clase.RUTINA && it.clave == k }?.valor?.let(::leeAcciones) }

    fun guardaRutina(nombre: String, acciones: List<Accion>, ver: String) {
        val k = llave(nombre)
        if (k.isEmpty() || acciones.isEmpty()) return
        pon(Clase.RUTINA, k, escribeAcciones(acciones), ver)
        anotaVista("rutina", Habitos.firma(acciones))
    }

    /** Rutinas ya guardadas o rechazadas: no se vuelven a proponer. */
    fun rutinasVistas(): Set<String> = todo().filter { it.clase == Clase.ELECCION && it.clave.startsWith("rutina:") }.map { it.clave.removePrefix("rutina:") }.toSet()
    fun rechazaRutina(acciones: List<Accion>) = anotaVista("rutina", Habitos.firma(acciones))

    /** Sugerencias a las que hoy ya se ha dicho que no. */
    fun sugerenciasRechazadasHoy(hoy: String): Set<String> = todo().filter { it.clase == Clase.ELECCION && it.clave.startsWith("sugerencia:$hoy:") }.map { it.clave.removePrefix("sugerencia:$hoy:") }.toSet()
    fun rechazaSugerencia(hoy: String, a: Accion) = anotaVista("sugerencia:$hoy", Habitos.firma(a))

    private fun anotaVista(tipo: String, firma: String) {
        todo() += Recuerdo(nuevoId(), Clase.ELECCION, "$tipo:$firma", "", "", reloj())
        guarda()
    }

    // ---------- preferencias ----------

    /** La app con la que se suele hacer algo con alguien («send_message:carmen» → «sms»), si se ha dicho igual dos veces seguidas. */
    fun preferencia(clave: String): String? = todo().lastOrNull { it.clase == Clase.PREFERENCIA && it.clave == clave }?.valor

    /** Anota una elección dicha explícitamente. A la segunda igual seguida, pasa a ser preferencia. */
    fun anotaEleccion(clave: String, valor: String, ver: String) {
        val v = Comprobador.llano(valor)
        if (v.isEmpty()) return
        val antes = todo().lastOrNull { it.clase == Clase.ELECCION && it.clave == clave }?.valor
        if (antes == v) { pon(Clase.PREFERENCIA, clave, v, ver); return }
        // una elección distinta deshace la preferencia anterior: vuelve a no suponer nada
        val l = todo()
        if (l.removeAll { it.clase == Clase.PREFERENCIA && it.clave == clave && it.valor != v }) guarda()
        pon(Clase.ELECCION, clave, v, ver)
    }

    // ---------- «Lo que he aprendido» ----------

    /** Lo que se enseña (las elecciones sueltas son de trabajo y no se enseñan). */
    fun lista(): List<Recuerdo> = todo().filter { it.clase != Clase.ELECCION && it.clase != Clase.HISTORIAL }.sortedByDescending { it.cuando }

    fun olvida(id: Long) { if (todo().removeAll { it.id == id }) guarda() }

    fun olvidaTodo() { cache = null; cofre.borra(perfil) }

    companion object {
        const val DUENO = "dueno"
        private val HUECO = Regex("\\{(\\d+)\\}")
        private val HUECO_EN_TEXTO = Regex("\\{(\\d+)\\}")
        private val NUMEROS = setOf(
            "cero", "un", "uno", "una", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve", "diez", "once", "doce", "trece",
            "catorce", "quince", "dieciseis", "diecisiete", "dieciocho", "diecinueve", "veinte", "treinta", "cuarenta", "cincuenta", "sesenta", "noventa", "cien",
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "fifteen", "twenty", "thirty", "forty", "fifty", "sixty", "hundred",
        )

        fun esNumero(w: String) = w.isNotEmpty() && (w.all(Char::isDigit) || w in NUMEROS)
        private fun fichas(s: String) = Comprobador.llano(s).split(' ').filter { it.isNotEmpty() }

        /** Formato propio, sin org.json, para que la lógica se pruebe en el ordenador: nombre␟k␞v␟… por acción, separadas por ␝. */
        fun escribeAcciones(l: List<Accion>) = l.joinToString("\u001D") { a -> (listOf(a.nombre) + a.datos.map { (k, v) -> "$k\u001E$v" }).joinToString("\u001F") }
        fun leeAcciones(s: String): List<Accion> = s.split('\u001D').filter { it.isNotEmpty() }.map { t ->
            val p = t.split('\u001F')
            Accion(p[0], p.drop(1).mapNotNull { kv -> kv.split('\u001E', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap())
        }
    }
}

/**
 * Un paso de un recorrido, por el rótulo de lo tocado y nunca por su posición (ADR 0003).
 * [que]: abre, pulsa, mantiene, enciende, apaga, escribe, baja, sube, atras, intro, espera.
 */
data class PasoGuardado(val que: String, val app: String = "", val tipo: String = "", val rotulo: String = "", val id: String = "", val texto: String = "") {
    companion object {
        private const val CAMPO = '\u001F'
        private const val PASO = '\u001D'
        fun escribeTodos(l: List<PasoGuardado>) = l.joinToString(PASO.toString()) { p -> listOf(p.que, p.app, p.tipo, p.rotulo, p.id, p.texto).joinToString(CAMPO.toString()) }
        fun leeTodos(s: String): List<PasoGuardado> = s.split(PASO).filter { it.isNotEmpty() }.mapNotNull { t ->
            val c = t.split(CAMPO)
            if (c.size != 6) null else PasoGuardado(c[0], c[1], c[2], c[3], c[4], c[5])
        }
    }
}
