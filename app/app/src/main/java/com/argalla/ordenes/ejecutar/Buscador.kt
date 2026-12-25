package com.argalla.ordenes.ejecutar

import com.argalla.ordenes.R
import com.argalla.ordenes.nucleo.Busqueda
import com.argalla.ordenes.nucleo.Comprobador
import com.argalla.ordenes.nucleo.Consulta
import com.argalla.ordenes.nucleo.Foto
import com.argalla.ordenes.nucleo.Guardia
import com.argalla.ordenes.nucleo.Pantalla
import com.argalla.ordenes.nucleo.Trozo

/**
 * Busca en la app que hay delante lo que pide la orden. Lee todo lo que la app tiene escrito en la lista (también lo que no se
 * ve: una página web lo tiene entero) y, si no está, salta al final de lo cargado y baja para que cargue más, hasta encontrarlo
 * o llegar al final de verdad. No usa ningún modelo: va en cualquier teléfono y nunca inventa. Solo lee y desplaza; «ábrelo»
 * toca lo encontrado, y solo si sigue siendo eso.
 */
class Buscador(
    private val pantalla: () -> Pantalla?,
    private val textos: (Int, Array<out Any>) -> String,
    /** Apunta en el registro; con `reservado`, el registro pone en su lugar que era de una app reservada. */
    private val apunta: (texto: String, reservado: Boolean) -> Unit,
    private val idioma: () -> java.util.Locale,
    private val reloj: () -> Long,
) {
    private companion object { const val PANTALLAS = 80; const val TOPE_MS = 45_000L; const val CADUCA_MS = 180_000L }

    private fun s(id: Int, vararg a: Any) = textos(id, a)

    /**
     * Lo encontrado: el texto tal como se dice, su posición en la lectura, el asa de lo que lo lleva y lo que pone esa cosa (para
     * comprobarlo antes de tocar). Un texto suelto sin asa propia lleva [SinAsa].
     */
    private class Hallazgo(val texto: String, val pos: Int, val asa: Any, val textoAsa: String)
    private class SinAsa(val texto: String)

    private var ultima: Consulta? = null
    private var appUltima = ""
    private var reservadaUltima = false
    private var cuando = 0L
    /** Los últimos que se dijeron (de tres en tres): «ábrelo» y «abre el segundo» hablan de estos. */
    private var lote: List<Hallazgo> = emptyList()
    /** Encontrados pero aún sin decir: «¿hay más?» sigue por aquí antes de seguir bajando. */
    private var porDecir: List<Hallazgo> = emptyList()
    /**
     * La última lectura de la lista y las posiciones de lo ya dicho en ella. Al bajar, lo dicho se lleva a la lectura nueva por el
     * trozo que se solapa: así dos filas iguales son dos cosas, también en listas que sueltan las filas que salen de la pantalla.
     */
    private var lectura: List<String> = emptyList()
    private val dichos = HashSet<Int>()

    private fun vigente(app: String) = ultima != null && app == appUltima && reloj() - cuando < CADUCA_MS

    /** «¿Hay más?» y «ábrelo» solo hablan de la última búsqueda si fue en esta misma app y hace poco: en otra app, «siguiente» es otra cosa. */
    fun hayBusquedaEn(app: String) = vigente(app)
    fun hayHallazgosEn(app: String) = vigente(app) && lote.isNotEmpty()

    /** Lo que se pulsaría con «ábrelo»: para enseñarlo antes si es un botón delicado. */
    fun textoDe(cual: Int): String? = lote.getOrNull(cual)?.texto

    fun olvida() { ultima = null; lote = emptyList(); porDecir = emptyList(); dichos.clear(); lectura = emptyList() }

    /** Pasa lo ya dicho de la lectura anterior a [nueva]: lo que la anterior y la nueva tienen en común está al final de una y al principio de otra. */
    private fun relee(nueva: List<String>) {
        val vieja = lectura.map(Comprobador::llano)
        val ahora = nueva.map(Comprobador::llano)
        var k = minOf(vieja.size, ahora.size)
        while (k > 0 && vieja.subList(vieja.size - k, vieja.size) != ahora.subList(0, k)) k--
        // la nueva empieza por toda la vieja (una página que lo tiene todo, o la misma pantalla): las posiciones no cambian
        val desplazamiento = vieja.size - k
        val seguian = dichos.filter { it >= desplazamiento }.map { it - desplazamiento }
        dichos.clear(); dichos += seguian
        lectura = nueva
    }

    /** Dice los tres siguientes y se guarda el resto. Solo cuenta como dicho lo que se dice. */
    private fun cuenta(l: List<Hallazgo>, p: Pantalla, traer: Boolean): String {
        lote = l.take(3)
        porDecir = l.drop(3)
        dichos += lote.map { it.pos }
        cuando = reloj()
        if (traer) lote.firstOrNull()?.asa?.takeIf { it !is SinAsa }?.let { a -> if (p.seVe(a) == false) p.trae(a) }
        return lote.joinToString(" · ") { "«${it.texto.take(140)}»" }
    }

    /** [mas]: sigue con la búsqueda anterior desde donde se quedó. [progreso] recibe lo que va haciendo, para enseñarlo. */
    suspend fun busca(orden: String, mas: Boolean, progreso: (String) -> Unit): Resultado {
        val p = pantalla() ?: return Resultado.Permiso("accesibilidad", s(R.string.falta_accesibilidad))
        var foto = p.quieta(200, 150)
        // lo que se encuentre en una app reservada se dice, pero sale marcado para que nadie lo apunte
        val reservada = foto.reservada
        fun fin(r: Resultado) = r.conReserva(reservada)
        val c = if (mas) ultima ?: return fin(Resultado.Error(s(R.string.b_sin_busqueda))) else sinLaApp(Busqueda.consulta(orden), foto.vista.app)
        if (c.vacia) return fin(Resultado.Error(s(R.string.b_que)))
        if (Guardia.pideIdentidad(foto.vista)) return fin(Resultado.Error(s(R.string.a_tu_identidad)))
        if (foto.vista.elementos.isEmpty()) return fin(Resultado.Error(s(R.string.pantalla_sin_texto)))
        if (mas && foto.vista.app != appUltima) return fin(Resultado.Error(s(R.string.b_sin_busqueda)))
        // «¿hay más?»: primero los que se encontraron y no se llegaron a decir
        if (mas && porDecir.isNotEmpty()) {
            val n = porDecir.size
            return fin(Resultado.Hecho(s(R.string.b_mas, n, cuenta(porDecir, p, traer = true))))
        }
        if (!mas) { dichos.clear(); porDecir = emptyList(); lectura = emptyList() }
        ultima = c
        appUltima = foto.vista.app
        reservadaUltima = reservada
        cuando = reloj()
        lote = emptyList()
        val t0 = reloj()
        fun ms() = reloj() - t0
        fun hallado(l: List<Hallazgo>, como: String): Resultado {
            apunta("${describe(c)}: ${l.size} $como, ${ms()} ms", reservada)
            val t = cuenta(l, p, traer = true)
            return fin(Resultado.Hecho(if (l.size == 1) s(R.string.b_uno, t) else s(R.string.b_varios, l.size, t)))
        }

        val vistas = HashSet<Int>()
        var pantallas = 0
        var ultimaFila = ""
        var alFinal = true
        // ¿se ha mirado lo que había por encima de donde estaba? Sí si empezaba arriba o si la app lo tenía escrito
        var miradoArriba = mas || foto.vista.alPrincipio
        while (true) {
            pantallas++
            // todo lo escrito en la lista, se vea o no; sin lista, lo que se ve. Siempre la misma lectura, para no repetir resultados
            // y lo que se ve y no está en esa lista: en algunas apps (Ajustes de Samsung) la zona que se desplaza no es la de la lista
            val enLista = p.todo(foto)
            val vistos = visibles(foto)
            val trozos = if (enLista.isEmpty()) vistos else enLista + vistos.filter { v ->
                val t = Comprobador.llano(v.texto)
                t.isNotEmpty() && enLista.none { Comprobador.llano(it.texto).contains(t) }
            }
            relee(trozos.map { it.texto })
            // en la primera lectura: si la app tiene escrito lo de arriba, también se ha mirado
            if (pantallas == 1 && trozos.indexOfFirst { it.visible } > 0) miradoArriba = true
            val l = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { casan(trozos, c) }
            if (l.isNotEmpty()) return hallado(l, "en la pantalla $pantallas")
            trozos.lastOrNull { it.texto.length >= 4 }?.let { ultimaFila = it.texto }
            if (!vistas.add(foto.firma)) break
            if (pantallas >= PANTALLAS || ms() > TOPE_MS) { alFinal = false; break }
            if (!foto.vista.sigue) break
            // lo cargado y no visto ya está mirado: se salta a lo último cargado y se baja desde ahí, para que la app cargue más
            trozos.lastOrNull()?.takeIf { !it.visible }?.let { p.trae(it.asa); foto = p.mira() }
            if (!p.desplaza(foto, true)) break
            progreso(s(R.string.b_buscando, pantallas + 1))
            foto = p.trasDesplazar(foto)
        }
        apunta("${describe(c)}: nada en $pantallas pantallas${if (alFinal) "" else " (sin llegar al final)"}, ${ms()} ms", reservada)
        val hasta = if (ultimaFila.isNotEmpty()) " " + s(R.string.b_hasta, ultimaFila.take(80)) else ""
        // si se acabó el tiempo sin llegar al final, se dice: «no está» sería mentira
        if (!alFinal) return fin(Resultado.Hecho(s(R.string.b_sin_acabar, describe(c)) + hasta))
        if (!miradoArriba) return fin(Resultado.Hecho(s(R.string.b_nada_abajo, describe(c)), vacio = !mas))
        return fin(Resultado.Hecho(s(if (mas) R.string.b_no_mas else R.string.b_nada, describe(c)) + hasta, vacio = !mas))
    }

    /**
     * Pulsa lo que encontró la última búsqueda (el [cual]-ésimo, desde 0), y solo si sigue siendo eso: si la lista ha reutilizado
     * esa fila para otra cosa, o la búsqueda ya no es la que se aceptó ([confirmado]), no toca nada.
     */
    fun abre(cual: Int, confirmado: String? = null): Resultado {
        val p = pantalla() ?: return Resultado.Permiso("accesibilidad", s(R.string.falta_accesibilidad))
        fun fin(r: Resultado) = r.conReserva(reservadaUltima)
        val h = lote.getOrNull(cual) ?: return fin(Resultado.Error(s(R.string.b_sin_ese)))
        if (confirmado != null && h.texto != confirmado) return fin(Resultado.Error(s(R.string.b_sin_ese)))
        val v = p.mira().vista
        if (v.app != appUltima) return fin(Resultado.Error(s(R.string.b_sin_busqueda)))
        if (Guardia.pideIdentidad(v)) return fin(Resultado.Error(s(R.string.a_tu_identidad)))
        val a = h.asa
        // un texto suelto, sin nada que tocar debajo: se pulsa por su texto, exacto
        if (a is SinAsa) return fin(if (p.pulsa(a.texto, a.texto)) Resultado.Hecho(s(R.string.hecho)) else Resultado.Error(s(R.string.b_sin_ese)))
        // la lectura de la pantalla corta los textos largos («…») y deja fuera botones de dentro: basta con que lo leído siga ahí
        val ahora = p.textoDe(a)?.let(Comprobador::llano)
        val era = Comprobador.llano(h.textoAsa.removeSuffix("…"))
        if (ahora == null || (ahora != era && !ahora.contains(era))) return fin(Resultado.Error(s(R.string.b_sin_ese)))
        if (p.seVe(a) == false) p.trae(a)
        return fin(if (p.tocaAsa(a)) Resultado.Hecho(s(R.string.hecho)) else Resultado.Error(s(R.string.b_sin_ese)))
    }

    /** «busca algo de Mercadona en Gmail» con Gmail delante: el nombre de la app no es lo que se busca. */
    private fun sinLaApp(c: Consulta, app: String): Consulta {
        val nombre = Comprobador.llano(app).split(' ').filter { it.length >= 3 }.toSet()
        if (nombre.isEmpty()) return c
        val p = c.palabras.filter { it !in nombre }
        return if (p.isEmpty() && c.cantidades.isEmpty() && c.meses.isEmpty()) c else c.copy(palabras = p)
    }

    private fun describe(c: Consulta) = (
        c.palabras + c.cantidades.map { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } +
            c.meses.map { java.time.Month.of(it).getDisplayName(java.time.format.TextStyle.FULL, idioma()) }
        ).joinToString(" ")

    private fun visibles(f: Foto) = f.vista.elementos.filter { it.texto.isNotBlank() }.map { Trozo(it.texto, true, f.asa(it.n) ?: SinAsa(it.texto)) }

    /** Lo que casa, con el asa de donde empieza cada cosa encontrada. La decisión es de [Busqueda.encuentra]. */
    private fun casan(l: List<Trozo>, c: Consulta): List<Hallazgo> =
        Busqueda.encuentra(c, l.map { it.texto }, dichos).map { Hallazgo(it.texto, it.desde, l[it.desde].asa, l[it.desde].texto) }
}
