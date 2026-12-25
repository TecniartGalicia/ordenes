package com.argalla.ordenes.nucleo

import kotlinx.coroutines.delay

/** La app de delante: su nombre y paquete, si es la pantalla de inicio, si es la nuestra y si es reservada (banco, pagos, contraseñas). */
data class Delante(val app: String, val paquete: String, val inicio: Boolean, val nuestra: Boolean, val reservada: Boolean, val telefono: Boolean = false)

/** Un trozo de texto de la app de delante. [asa] es lo que el adaptador necesita para traerlo a la vista o tocarlo; nadie más lo mira. */
class Trozo(val texto: String, val visible: Boolean, val asa: Any)

/**
 * La pantalla de delante ya leída: la vista numerada que ve el modelo y, por número, el asa de cada cosa.
 * [reservada]: es de una app de la que no se apunta nada de lo que se lee (la decide [Guardia.esReservada] al leerla).
 * [lista]: el asa de la zona que se desplaza, si la hay.
 * [cargando]: se ve una rueda de carga, o una página web grande que aún no ha entregado su texto.
 * [sinPagina]: es un navegador y solo se ve su barra: la página no se puede leer (todavía).
 */
class Foto(val vista: Vista, val reservada: Boolean = false, private val asas: Map<Int, Any> = emptyMap(), val lista: Any? = null, val cargando: Boolean = false, val sinPagina: Boolean = false) {
    fun asa(n: Int): Any? = asas[n]
    val firma = vista.hashCode()

    companion object {
        /**
         * Si la pantalla aún carga. [hayPagina]: se ve una página web; [paginaVacia]: es grande y no tiene texto. [ruedas]: por cada rueda de carga a la vista, si está
         * dentro de la página. La barra del propio navegador no cuenta con la página ya entregada: se queda puesta mientras bajan los
         * anuncios (o al 100 %, 24-12, Chrome) y hacía esperar unos 4 s en cada paso.
         */
        fun carga(navegador: Boolean, hayPagina: Boolean, paginaVacia: Boolean, ruedas: List<Boolean>): Boolean = paginaVacia || ruedas.any { !navegador || !hayPagina || it }
    }

    /** Tres cosas de la pantalla (la primera, la del medio y la última) para ver si se mueven sin volver a leerla entera. */
    fun sondas(): List<Any> = asas.keys.sorted().let { k -> if (k.isEmpty()) emptyList() else listOf(k.first(), k[k.size / 2], k.last()).distinct().mapNotNull(asas::get) }
}

/**
 * La pantalla de delante: leerla, esperar a que se quede quieta y tocar en ella. La usan el agente, la búsqueda y la sesión;
 * ninguno sabe de nodos de Android. Adaptadores: la accesibilidad de Android (`ServicioPantalla`) y uno de guion en las pruebas.
 *
 * Los números de [toca], [mantiene] y [escribe] son los de la [Foto] que se pasa: si la pantalla cambió desde entonces, quien
 * llama tiene que volver a mirar. Nada de esto escribe contraseñas: [escribe] devuelve false en un campo de contraseña.
 */
interface Pantalla {
    fun delante(): Delante
    fun mira(): Foto

    /** Espera a que la pantalla deje de moverse y termine de cargar (hasta unos 4,5 s) y la devuelve. */
    suspend fun quieta(primera: Long = 500, paso: Long = 350): Foto {
        delay(primera)
        var a = mira()
        repeat(11) {
            delay(paso)
            val b = mira()
            if (b.firma == a.firma && b.vista.elementos.isNotEmpty() && !b.cargando) return b
            a = b
        }
        return a
    }

    /**
     * La pantalla tras tocar, abrir o escribir: espera primero (hasta [espera] ms) a que cambie algo más que lo escrito en un campo, y
     * luego a que se quede quieta. Sin lo primero, los resultados de un buscador que tardan un segundo no se veían nunca (23-12).
     */
    suspend fun trasPaso(antes: Foto, espera: Long): Foto {
        val era = antes.vista.sinCampos()
        var falta = espera
        while (falta > 0) {
            delay(minOf(250, falta)); falta -= 250
            val f = mira()
            if (f.vista.elementos.isNotEmpty() && f.vista.sinCampos() != era) break
        }
        return quieta(150, 350)
    }

    /** La pantalla tras pedir un desplazamiento, cuando ha terminado de moverse. */
    suspend fun trasDesplazar(antes: Foto): Foto = quieta(150, 150)

    /** Todo lo escrito en la zona que se desplaza de [f], se vea o no (una página web lo tiene entero). Nada de contraseñas. */
    suspend fun todo(f: Foto): List<Trozo>

    fun toca(f: Foto, n: Int): Boolean
    fun mantiene(f: Foto, n: Int): Boolean
    fun escribe(f: Foto, n: Int, texto: String): Boolean
    fun desplaza(f: Foto, abajo: Boolean): Boolean

    fun tocaAsa(asa: Any): Boolean
    /** Lleva a la vista algo que la app tiene escrito más abajo o más arriba. */
    fun trae(asa: Any): Boolean
    /** ¿Sigue ahí y se ve? null si ya no existe. */
    fun seVe(asa: Any): Boolean?
    /** Lo que pone ahora en esa cosa (como en [todo]); null si ya no existe. Para no tocar una fila que la lista ha reutilizado para otra. */
    fun textoDe(asa: Any): String?

    fun intro(): Boolean
    /** «back», «home», «recents» o «notifications». */
    fun ve(donde: String): Boolean

    /** Lo que tocaría «pulsa [objetivo]», para que [Guardia] juzgue lo que se toca de verdad y no lo que se dijo. */
    fun queTocaria(objetivo: String): String?
    /** Pulsa lo que [queTocaria] diga; con [rotulo], solo si sigue siendo eso. */
    fun pulsa(objetivo: String, rotulo: String? = null): Boolean

    /** El teléfono está bloqueado o con la pantalla apagada: no se toca nada. */
    fun bloqueada(): Boolean
}
