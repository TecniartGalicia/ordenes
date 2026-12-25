package com.argalla.ordenes.ejecutar

import com.argalla.ordenes.R
import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.memoria.PasoGuardado
import com.argalla.ordenes.nucleo.Ancla
import com.argalla.ordenes.nucleo.Foto
import com.argalla.ordenes.nucleo.Guardia
import com.argalla.ordenes.nucleo.Guion
import com.argalla.ordenes.nucleo.Idioma
import com.argalla.ordenes.nucleo.LecturaLarga
import com.argalla.ordenes.nucleo.Pantalla
import com.argalla.ordenes.nucleo.Paso
import com.argalla.ordenes.nucleo.Recorridos
import com.argalla.ordenes.nucleo.Vista
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** El modelo grande que decide cada paso. Adaptadores: `MotorAgente` (LiteRT-LM en el teléfono) y uno de guion en las pruebas. */
interface Cerebro {
    val hay: Boolean
    suspend fun prepara()
    /** Contesta con dos líneas, `think: …` y `do: …`, ajustadas a [formato]. */
    /** [aparte]: una pregunta suelta con otras instrucciones: no toca lo que ya tenga leído para los pasos de una tarea. */
    suspend fun piensa(sistema: String, turno: String, formato: String, aparte: Boolean = false): String
    /** Ya no hace falta por ahora: lo suelta al rato. */
    fun descansa()
}

/** Con quién habla el agente mientras trabaja: la tarjeta flotante con «Parar», o una de prueba. */
interface Interlocutor {
    fun progreso(t: String)
    suspend fun confirma(t: String): Boolean
    /** null: el dueño ha parado. */
    suspend fun pregunta(t: String): String?
    fun final(t: String)
    fun quita()
}

/** Lo que el agente necesita del teléfono además de la pantalla. */
interface Telefono {
    /** Los nombres de las apps instaladas, para el modelo. */
    fun apps(): List<String>
    /** Abre una app por su nombre (Ajustes, por su buscador). */
    suspend fun abre(app: String): Boolean
    /** RAM total, en MB. */
    val ramMb: Long
    fun idioma(): Idioma
    /** Fecha y hora del teléfono, en inglés («Thursday 26 October 2023, 15:34»), para «mañana» o «la semana que viene». */
    fun ahora(): String = ""
}

/** Android ya no deja dibujar encima (pasa tras actualizar la app): hay que volver a dar el permiso de accesibilidad. */
class SinPermisoPantalla : RuntimeException()

/**
 * Hace una orden dentro de otras apps: mira la pantalla, decide un paso, lo da y vuelve a mirar.
 *
 * Todo lo que toca el teléfono entra por costuras ([Pantalla], [Cerebro], [Interlocutor], [Telefono]): el bucle se prueba entero
 * con adaptadores de guion. Lo que salió bien se guarda en la [Memoria] como recorrido (ADR 0003); lo delicado lo decide [Guardia].
 */
class Agente(
    private val pantalla: () -> Pantalla?,
    private val cerebro: Cerebro,
    private val telefono: Telefono,
    /** La memoria de quien da la orden (para los recorridos). */
    private val memoria: () -> Memoria,
    private val interlocutor: (parar: () -> Unit) -> Interlocutor,
    private val textos: (Int, Array<out Any>) -> String,
    /** Apunta en el registro; con `reservado`, el registro pone en su lugar que era de una app reservada. */
    private val apunta: (texto: String, reservado: Boolean) -> Unit,
    /** Dónde se lee la pantalla: fuera del hilo principal (en las pruebas, en el mismo). */
    private val fondo: kotlin.coroutines.CoroutineContext = kotlinx.coroutines.Dispatchers.Default,
    /** Solo en la versión de pruebas: apunta las instrucciones y cada turno enteros, tal como los lee el modelo, para sacar de
     *  las tareas bien hechas los datos de entrenamiento del agente (plan del asistente, fase 4). */
    private val grabaTurnos: Boolean = false,
) {
    private companion object {
        const val PASOS = 25; const val REPETIDOS = 3
        /** Pantallas ya vistas seguidas antes de dejarle solo contestar. */
        const val SIN_NOVEDAD = 4
        const val CONTRASENA = -1; const val SIN_IDENTIDAD = -2; const val CAMBIO = -3; const val BLOQUEADO = -4
        /** Lo que se espera a que un paso cambie la pantalla: abrir una app o buscar tarda más que pulsar. */
        const val ESPERA_ABRIR = 3_000L; const val ESPERA_BUSCAR = 2_500L; const val ESPERA_TOCAR = 1_200L
        /** Pantallas que se bajan como mucho para resumir. */
        const val BAJADAS = 8
        /** El agente ocupa 4–5 GB al pensar: con menos de unos 8 GB de RAM (el sistema dice ~7,3) el teléfono lo cerraría a la mitad. */
        const val RAM_MINIMA_MB = 6_500L
    }

    private fun s(id: Int, vararg a: Any) = textos(id, a)

    /** null si puede hacer algo ahora; si no, por qué (con el permiso que falta, si es eso). Lo mira quien decide si una orden va al agente. */
    fun porQueNo(): Resultado? = when {
        pantalla() == null -> Resultado.Permiso("accesibilidad", s(R.string.falta_accesibilidad))
        telefono.ramMb < RAM_MINIMA_MB -> Resultado.Error(s(R.string.a_poca_ram, telefono.ramMb / 1024.0))
        !cerebro.hay -> Resultado.Permiso("agente", s(R.string.sin_agente))
        else -> null
    }

    fun disponible(): Boolean = porQueNo() == null

    /**
     * [aqui]: la orden se dio con una app delante y es sobre ella: se sigue desde esa pantalla, sin volver a inicio.
     * [callado]: el resultado lo enseña quien llama (la burbuja). [reservado]: se empieza en una app reservada.
     * Si en algún paso se pasa por una app reservada, el resultado sale con `reservado`: quien lo reciba no lo apunta.
     */
    suspend fun hace(orden: String, yaHechas: List<String>, aqui: Boolean = false, callado: Boolean = false, reservado: Boolean = false, hilo: String = ""): Resultado {
        porQueNo()?.let { return it }
        val p = pantalla() ?: return Resultado.Permiso("accesibilidad", s(R.string.falta_accesibilidad))
        apunta("empieza: «$orden»", reservado)
        var ronda: Ronda? = null
        return try {
            coroutineScope {
                val trabajo = async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    Ronda(p, orden, yaHechas, aqui, callado, reservado, hilo) { coroutineContext[kotlinx.coroutines.Job]!!.cancel(Parado()) }.also { ronda = it }.corre()
                }
                trabajo.await()
            }
        } catch (_: Parado) { Resultado.Error(s(R.string.a_parado), ronda?.vioReservada == true)
        } catch (_: SinPermisoPantalla) { Resultado.Permiso("accesibilidad", s(R.string.falta_accesibilidad))
        } finally { cerebro.descansa() }
    }

    private class Parado : CancellationException("parado por el usuario")

    /** Leer la pantalla son muchas llamadas a Android: fuera del hilo principal. */
    private suspend fun Pantalla.leida(): com.argalla.ordenes.nucleo.Foto = kotlinx.coroutines.withContext(fondo) { mira() }

    private inner class Ronda(private val p: Pantalla, private val orden: String, yaHechas: List<String>, private val aqui: Boolean, private val callado: Boolean, private val reservado: Boolean, private val hilo: String, parar: () -> Unit) {
        private val tarjeta = interlocutor(parar)
        private val hechas = yaHechas.map { "already done before, do not repeat: $it" }.toMutableList()
        private var escrito = ""
        private val cambiados = HashSet<String>()
        /** Lo que se va haciendo, por rótulos, para guardarlo si la tarea sale bien. */
        private val grabados = ArrayList<PasoGuardado>()
        /** Lo que ha contestado el dueño en esta tarea: también son palabras suyas para escribir en un mensaje. */
        private val respuestas = ArrayList<String>()
        /** No se le dejó escribir algo inventado: ya puede preguntar qué escribir, aunque sea en los primeros pasos. */
        private var debePreguntar = false
        /** «Resume esto», «¿qué ves?» sobre la app de delante: solo mirar y contestar (plan de conversación, D1, D2 y D4). */
        private val soloLeer = aqui && LecturaLarga.soloLeer(orden) && !LecturaLarga.nombraOtra(orden, telefono.apps(), p.delante().app)
        /** La lista de apps va en el turno solo cuando puede hacer falta abrir una: al empezar sin app, si una no se abrió o si da vueltas. */
        private var conApps = !aqui
        private fun apps(): List<String> = if (conApps) telefono.apps() else emptyList()
        private var grabable = !reservado
        private suspend fun mira() = p.leida()
        var vioReservada = reservado; private set

        suspend fun corre(): Resultado {
            var fin: Resultado? = null
            try {
                if (soloLeer) { fin = lee().conReserva(vioReservada); return fin }
                // lo aprendido dentro de una app solo vale para esa app y empezando desde ella
                val clave = if (aqui) "@${mira().vista.app}: $orden" else orden
                if (aqui) hechas += "the owner is already looking at the app shown below and asked from there: the request is about this screen. Work from here; do not open another app unless the request names it"
                // 23-12: con el chat bueno abierto salió de él y escribió en otro
                if (aqui) Guion.chatAbierto(mira().vista, orden)?.let { (titulo, campo) ->
                    hechas += "the chat \"$titulo\" is already open and seems to be the one in the request: if it is, write the message in field $campo here instead of looking for it elsewhere"
                }
                val guardado = memoria().recorrido(clave)
                // un recorrido guardado empieza siempre en la pantalla de inicio
                if (!aqui && guardado != null) p.ve("home")
                if (guardado != null) {
                    // que termine de volver a la pantalla de inicio: abrir una app a mitad de esa animación no llega a abrirla (visto en el S25)
                    p.quieta()
                    // mientras se repite lo guardado, el modelo se va cargando por si hace falta al final
                    val hechos = coroutineScope {
                        val carga = async { cerebro.prepara() }
                        val h = repite(guardado)
                        apunta("REPETIDO ${h.coerceAtLeast(0)}/${guardado.size} pasos", false)
                        if (h >= 0) { tarjeta.progreso(s(R.string.a_pensando)); carga.await() } else carga.cancel()
                        h
                    }
                    if (hechos == CONTRASENA) { fin = Resultado.Error(s(R.string.a_contrasena), vioReservada); return fin }
                    if (hechos == SIN_IDENTIDAD) { fin = Resultado.Error(s(R.string.a_sin_identidad), vioReservada); return fin }
                    if (hechos == BLOQUEADO) { fin = Resultado.Error(s(R.string.a_bloqueado), vioReservada); return fin }
                    if (hechos == CAMBIO) hechas += "a saved route for this request was being repeated, but the screen changed while the owner was deciding: look at the screen and continue from here"
                    else
                    if (hechos < guardado.size) {
                        memoria().olvidaRecorrido(clave)
                        hechas += "the first $hechos steps of a saved route for this request were repeated; the next one no longer fits this screen. Continue from here"
                    } else hechas += "all the saved steps for this request were repeated. Look at the screen: if it is finished, say done with the result"
                } else {
                    tarjeta.progreso(s(R.string.a_preparando))
                    cerebro.prepara()
                    // sin app delante, el primer paso se decide sin moverse: si basta con contestar, no se toca nada
                    if (!aqui) empieza()?.let { fin = it; return it }
                }
                fin = bucle().conReserva(vioReservada)
                val f0 = fin
                // si lo guardado se repitió y aun así acabó en «no he podido», ese recorrido no sirve: se olvida
                if (guardado != null && (f0 is Resultado.Error || f0 is Resultado.Hecho && Guion.pareceFallo(f0.texto))) memoria().olvidaRecorrido(clave)
                // de una app reservada no se guardan rótulos en la memoria
                if (f0 is Resultado.Hecho && !Guion.pareceFallo(f0.texto) && grabable && !vioReservada && grabados.isNotEmpty()) memoria().aprendeRecorrido(clave, grabados.toList(), s(R.string.a_recorrido, clave.removePrefix("@"), grabados.size))
                return fin
            } finally {
                when (val f = fin) {
                    is Resultado.Hecho -> if (callado) tarjeta.quita() else tarjeta.final(f.texto)
                    is Resultado.Error -> if (callado) tarjeta.quita() else tarjeta.final(f.texto)
                    else -> tarjeta.quita()
                }
            }
        }

        /**
         * «Resume esto», «¿qué ves?»: junta el texto (bajando si es para resumir), vuelve donde estaba y contesta. No toca nada ni
         * sale de la app, y no necesita ir paso a paso: el modelo solo lee y contesta.
         */
        private suspend fun lee(): Resultado = coroutineScope {
            val carga = async { cerebro.prepara() }
            tarjeta.progreso(s(R.string.a_leyendo))
            if (p.bloqueada()) { carga.cancel(); return@coroutineScope Resultado.Error(s(R.string.a_bloqueado)) }
            var foto = p.quieta(150, 250)
            if (Guardia.pideIdentidad(foto.vista)) {
                if (!esperaIdentidad()) { carga.cancel(); return@coroutineScope Resultado.Error(s(R.string.a_sin_identidad)) }
                foto = p.quieta()
            }
            // una página web entrega su texto un poco después de verse: se le dan unos segundos más
            var vueltas = 0
            while ((foto.cargando || foto.sinPagina) && vueltas++ < 10) { delay(500); foto = mira() }
            if (foto.reservada) vioReservada = true
            val app = foto.vista.app
            val lectura = LecturaLarga()
            // la barra del navegador no es la página: antes se resumía «google.com y varios botones» (23-12)
            if (foto.sinPagina && LecturaLarga.esLarga(orden)) { carga.cancel(); return@coroutineScope Resultado.Error(s(R.string.a_sin_texto)) }
            if (LecturaLarga.esLarga(orden)) recoge(foto, lectura)
            // lo que se ve, con los textos cortados enteros
            else if (foto.vista.elementos.any { it.texto.isNotEmpty() }) lectura.pon(LecturaLarga.entero(foto.vista, p.todo(foto)).lines().drop(1))
            val partes = lectura.partes()
            apunta("LEE «$app»: ${lectura.texto.length} letras en ${partes.size} partes${if (lectura.recortado) " (hay más)" else ""}", vioReservada)
            if (partes.isEmpty()) { carga.cancel(); return@coroutineScope Resultado.Error(s(R.string.a_sin_texto)) }
            carga.await()
            val sistema = LecturaLarga.sistema(telefono.idioma())
            suspend fun di(turno: String): String? {
                val t = System.nanoTime()
                val salida = cerebro.piensa(sistema, turno, LecturaLarga.FORMATO, aparte = true)
                if (grabaTurnos) par(turno, salida, vioReservada)
                apunta("--- lee, ${(System.nanoTime() - t) / 1_000_000} ms", false)
                apunta(salida, vioReservada)
                return LecturaLarga.lee(salida)
            }
            val notas = ArrayList<String>()
            if (partes.size > 1) partes.forEachIndexed { i, x ->
                tarjeta.progreso(s(R.string.a_leyendo_parte, i + 1, partes.size))
                di(LecturaLarga.turno(orden, app, x, i + 1, partes.size, ""))?.let { notas += it }
            }
            val turno = if (partes.size > 1) LecturaLarga.turnoFinal(orden, app, notas) else LecturaLarga.turno(orden, app, partes[0], 1, 1, hilo)
            var r = di(turno) ?: return@coroutineScope Resultado.Error(s(R.string.a_rendido))
            // con datos que no están en el texto, se le pide otra vez; si insiste en una cifra que no está, no se da por bueno (un nombre
            // puede estar traducido)
            val leidas = Ancla.palabras(lectura.texto) + Ancla.palabras(app) + Ancla.palabras(orden)
            if (!Ancla.anclada(r, leidas) || LecturaLarga.inventadas(r, leidas).isNotEmpty()) {
                apunta("RESPUESTA SIN ANCLA: $r", vioReservada)
                r = di(turno + "\nYour answer before had names or numbers that are not in the text. Use only what the text says.\n") ?: r
                if (LecturaLarga.inventadas(r, leidas).isNotEmpty()) return@coroutineScope Resultado.Error(s(R.string.a_rendido))
            }
            Resultado.Hecho(if (lectura.recortado) r + " " + s(R.string.a_solo_principio) else r)
        }

        /** Junta el texto de la pantalla y, si la app no lo tiene todo escrito, baja a por más; al acabar vuelve donde estaba. */
        private suspend fun recoge(primera: Foto, lectura: LecturaLarga) {
            suspend fun textos(f: Foto): List<String> {
                val enLista = p.todo(f).map { it.texto }
                // lo que se ve fuera de la lista (el título, el nombre del chat); lo cortado ya está entero en la lista
                val fuera = f.vista.elementos.filter { it.tipo != "field" && it.tipo != "icon" && it.texto.isNotBlank() }.map { it.texto }
                    .filter { t -> enLista.none { it.replace('"', '\'').contains(t.removeSuffix("…")) } }
                return fuera + enLista
            }
            lectura.pon(textos(primera))
            var foto = primera
            var bajadas = 0
            while (bajadas < BAJADAS && foto.vista.sigue && !lectura.llena) {
                if (!p.desplaza(foto, true)) break
                bajadas++
                val nueva = p.trasDesplazar(foto)
                // si ya no es la misma app, lo de ahora no es lo que se pidió leer
                if (nueva.vista.app != primera.vista.app || nueva.reservada != primera.reservada) { bajadas = 0; break }
                foto = nueva
                if (lectura.pon(textos(foto)) == 0) break
            }
            // arriba del todo no se sube más: en muchas apps eso recarga la página
            repeat(bajadas) { if (!foto.vista.alPrincipio && p.desplaza(foto, false)) foto = p.trasDesplazar(foto) }
        }

        /**
         * El primer paso cuando se pidió al asistente directamente (sin app delante): o contesta (un saludo, una pregunta), o abre
         * la app que hace falta. Cualquier otro paso empieza desde la pantalla de inicio, como antes. Devuelve el resultado si ya
         * ha terminado. Abrir una app pasa por la Guardia igual que en el bucle.
         */
        private suspend fun empieza(): Resultado? {
            val vacia = Vista("(none)", emptyList())
            val t = System.nanoTime()
            val inicio = Guion.turnoInicio(orden, hechas, telefono.ahora(), hilo, telefono.apps())
            val salida = cerebro.piensa(Guion.sistema(telefono.idioma()), inicio, Guion.formato(vacia, preguntar = false))
            if (grabaTurnos) { apunta("SISTEMA " + org.json.JSONObject.quote(Guion.sistema(telefono.idioma())), false); par(inicio, salida, reservado) }
            val paso = Guion.lee(salida)
            apunta("--- paso 0 (sin app delante), ${(System.nanoTime() - t) / 1_000_000} ms: ${paso?.let { it::class.simpleName } ?: "ilegible"}", false)
            apunta(salida, reservado)
            when (paso) {
                is Paso.Fin -> return Resultado.Hecho(paso.texto.ifEmpty { s(R.string.hecho) })
                is Paso.Abre -> {
                    when (Guardia.mira(vacia, paso)) {
                        Guardia.Veredicto.NUNCA -> return Resultado.Error(s(R.string.a_contrasena))
                        Guardia.Veredicto.CONFIRMAR -> {
                            apunta("CONFIRMA: ${dicho(vacia, paso)}", reservado)
                            if (!tarjeta.confirma(pregunta(vacia, paso))) throw Parado()
                        }
                        Guardia.Veredicto.ADELANTE -> Unit
                    }
                    tarjeta.progreso(cuenta(vacia, paso))
                    if (telefono.abre(paso.app)) {
                        Recorridos.guarda(vacia, paso)?.let { grabados += it }
                        hechas += "open \"${paso.app}\" -> now in ${paso.app}"
                        conApps = false
                    } else {
                        hechas += "open \"${paso.app}\" -> FAILED"
                        p.ve("home")
                    }
                }
                else -> p.ve("home")
            }
            return null
        }

        /** Una línea por paso con lo que leyó el modelo y lo que contestó: de las tareas bien hechas salen los datos de entrenamiento. */
        private fun par(turno: String, salida: String, reservada: Boolean) =
            apunta("PAR " + org.json.JSONObject().put("turno", turno).put("salida", salida).toString(), reservada)

        private suspend fun bucle(): Resultado {
            val sistema = Guion.sistema(telefono.idioma())
            if (grabaTurnos) apunta("SISTEMA " + org.json.JSONObject.quote(sistema), false)
            var anterior: Pair<Int, Paso>? = null
            var veces = 0
            var fallos = 0
            val visitas = HashMap<Int, Int>()
            // lo que no ha cambiado nada en una pantalla no se vuelve a hacer en ella (de OpenPhoneUse, MIT)
            val sinEfecto = HashSet<Pair<Int, Paso>>()
            var sinNovedad = 0
            var cierre = false
            var avisadoAncla = false
            // palabras de todas las pantallas vistas: una respuesta con números o nombres que no salen en ninguna es inventada
            val vistas = HashSet<String>()
            // la pantalla que dejó el paso anterior, ya quieta: no se espera otra vez
            var dejada: Foto? = null
            // la vez anterior ya se volvió a mirar porque la pantalla había cambiado: en una que cambia sin parar (un reloj), se sigue
            var remirada = false
            repeat(PASOS) { i ->
                if (p.bloqueada()) return Resultado.Error(s(R.string.a_bloqueado))
                var foto = dejada ?: p.quieta()
                dejada = null
                if (Guardia.pideIdentidad(foto.vista)) {
                    if (!esperaIdentidad()) return Resultado.Error(s(R.string.a_sin_identidad))
                    hechas += "the owner verified their identity on the phone (fingerprint, face or PIN); continue"
                    foto = p.quieta()
                }
                // Volver a una pantalla ya vista es dar vueltas: se le dice, y si hay buscador, que lo use
                val vuelta = visitas.merge(foto.firma, 1, Int::plus)!!
                vistas += Ancla.palabras(foto.vista.comoTexto())
                // pantallas ya vistas una y otra vez: a la cuarta seguida solo se le deja contestar
                sinNovedad = if (vuelta > 1) sinNovedad + 1 else 0
                if (!cierre && (sinNovedad >= SIN_NOVEDAD || i == PASOS - 1)) {
                    cierre = true
                    hechas += "you have looked enough: answer now with done (what you found or did) or fail (why it cannot be done)"
                }
                if (vuelta == 2 || vuelta == 4) {
                    conApps = true
                    val enAjustes = Regex("(?i)ajustes|settings|configuraci").containsMatchIn(foto.vista.app)
                    hechas += "you are back on a screen you already saw in this task, so the last steps led nowhere; do something different" +
                        (if (enAjustes) ": open \"Ajustes\" again, which shows the settings search, and type the name of the setting" else "")
                }
                val t = System.nanoTime()
                val turno = Guion.turno(orden, hechas, foto.vista, i + 1, PASOS, telefono.ahora(), hilo, apps())
                conApps = false
                val salida = cerebro.piensa(sistema, turno, if (cierre) Guion.formatoCierre() else Guion.formato(foto.vista, preguntar = i >= 3 || debePreguntar))
                if (grabaTurnos) par(turno, salida, reservado || vioReservada || foto.reservada)
                val paso = Guion.lee(salida)
                // se mira en cada paso: la tarea puede empezar en inicio y acabar dentro del banco
                val reservada = reservado || vioReservada || foto.reservada
                if (reservada) { vioReservada = true; grabable = false }
                apunta("--- paso ${i + 1}, ${(System.nanoTime() - t) / 1_000_000} ms: ${paso?.let { it::class.simpleName } ?: "ilegible"}", false)
                apunta("${foto.vista.comoTexto()}$salida", reservada)
                if (paso == null) { if (++fallos > 2) return Resultado.Error(s(R.string.a_rendido)); return@repeat }
                // Mismo paso con la misma pantalla: no ha servido de nada
                if (anterior == foto.firma to paso) { if (++veces >= REPETIDOS) return Resultado.Error(s(R.string.a_rendido)) } else veces = 0
                anterior = foto.firma to paso
                if (foto.firma to paso in sinEfecto) {
                    hechas += "NOT DONE: " + dicho(foto.vista, paso) + " was already done on this same screen and changed nothing. Do something different, or say done or fail"
                    if (sinEfecto.size >= REPETIDOS) cierre = true
                    return@repeat
                }
                // en un mensaje solo se escriben palabras del dueño: una plantilla o un texto inventado no se escribe (23-12)
                if (paso is Paso.Escribe && foto.vista.elemento(paso.n)?.let { Guion.esCampoDeMensaje(it) } == true && !Guion.textoPermitido(paso.texto, orden, respuestas)) {
                    apunta("NO ESCRIBE: ${paso.texto}", reservada)
                    hechas += "did not type \"${paso.texto}\": in a message write only the owner's own words from the request; if the request does not say what to write, ask the owner what to write"
                    debePreguntar = true
                    return@repeat
                }
                when (paso) {
                    is Paso.Fin -> {
                        // una respuesta con datos que no salen en ninguna pantalla vista: se le avisa una vez
                        if (!avisadoAncla && visitas.isNotEmpty() && !Ancla.anclada(paso.texto, vistas)) {
                            avisadoAncla = true
                            apunta("RESPUESTA SIN ANCLA: ${paso.texto}", reservada)
                            hechas += "your answer \"${paso.texto}\" has values that appear on no screen you saw, so it may be invented: answer only with what the screen shows, copied exactly, or say fail"
                            return@repeat
                        }
                        return Resultado.Hecho(paso.texto.ifEmpty { s(R.string.hecho) })
                    }
                    is Paso.NoPuede -> return Resultado.Error(s(R.string.a_no_puedo, paso.texto))
                    is Paso.Pregunta -> {
                        // El dueño no sabe dónde está cada ajuste ni tiene que dar permiso para lo que ya pidió: eso se resuelve aquí
                        // sin tildes ni signos: así la regla no depende de cómo trate las tildes cada motor de expresiones regulares
                        val q = com.argalla.ordenes.nucleo.Comprobador.llano(paso.texto)
                        if (Regex("^(donde (puedo|esta|se encuentra|encuentro|busco|hay|tengo)|como (puedo|hago|encuentro|activo|desactivo|llego|accedo|cambio|quito|pongo|se (activa|desactiva|hace|cambia|quita|pone))|en que (menu|parte|ajuste|opcion|pantalla|seccion)|where (is|are|can|do|should)|how (do|can|should) i|which (option|setting|menu|screen))\\b").containsMatchIn(q)) {
                            apunta("PREGUNTA EVITADA: ${paso.texto}", reservada)
                            hechas += "did not ask \"${paso.texto}\": the owner does not know where things are; find it yourself (search box, scroll, menus)"
                            return@repeat
                        }
                        if (Regex("^(quieres que|deseas que|te parece que|puedo|debo|want me to|do you want me|should i|shall i|can i|may i)\\b").containsMatchIn(q)) {
                            apunta("PREGUNTA EVITADA: ${paso.texto}", reservada)
                            hechas += "did not ask \"${paso.texto}\": the owner already asked for this task, so go ahead (risky taps are confirmed automatically)"
                            return@repeat
                        }
                        apunta("PREGUNTA: ${paso.texto}", reservada)
                        val r = tarjeta.pregunta(paso.texto) ?: throw Parado()
                        respuestas += r
                        hechas += "asked the owner \"${paso.texto}\" and the owner answered: \"$r\""
                        return@repeat
                    }
                    else -> Unit
                }
                // Se mira otra vez justo antes de tocar: la pantalla puede haber cambiado mientras el modelo pensaba
                var ahora = mira()
                if (ahora.firma != foto.firma && numero(paso) > 0 && !igual(foto, ahora, paso)) { anterior = null; return@repeat }
                // «atrás», bajar o Intro no llevan número: si mientras pensaba llegó otra pantalla, eran para la anterior
                if (paso is Paso.Atras || paso is Paso.Intro || paso is Paso.Baja || paso is Paso.Sube) {
                    if (!remirada && ahora.vista.sinCampos() != foto.vista.sinCampos()) { remirada = true; anterior = null; return@repeat }
                }
                remirada = false
                var permitido = ""
                when (Guardia.mira(ahora.vista, paso)) {
                    Guardia.Veredicto.NUNCA -> return Resultado.Error(s(R.string.a_contrasena))
                    Guardia.Veredicto.CONFIRMAR -> {
                        apunta("CONFIRMA: ${dicho(ahora.vista, paso)}", reservada)
                        if (!tarjeta.confirma(pregunta(ahora.vista, paso))) { if (p.bloqueada()) return Resultado.Error(s(R.string.a_bloqueado)); throw Parado() }
                        // mientras se decidía la pantalla ha podido cambiar o bloquearse: se toca solo si sigue siendo lo mismo
                        if (p.bloqueada()) return Resultado.Error(s(R.string.a_bloqueado))
                        val tras = mira()
                        if (!sigueIgual(ahora, tras, paso)) { hechas += dicho(ahora.vista, paso) + " -> the screen changed while the owner decided: not done; look again"; anterior = null; return@repeat }
                        ahora = tras
                        permitido = " (the owner approved it)"
                    }
                    Guardia.Veredicto.ADELANTE -> Unit
                }
                // Un interruptor se pulsa una vez: si el modelo quiere volver a pulsarlo es que duda, no que haga falta
                val casilla = ahora.vista.elemento(numero(paso))?.takeIf { it.puesto != null && paso is Paso.Pulsa }
                if (casilla != null && !cambiados.add("${ahora.vista.app}/${casilla.texto}/${casilla.id}")) {
                    hechas += "\"${rotulo(ahora.vista, casilla.n)}\" was already switched before and is ${casilla.estado}: not touched again. If that is what was requested, say done"
                    return@repeat
                }
                tarjeta.progreso(cuenta(ahora.vista, paso))
                val ok = da(ahora, paso)
                if (paso is Paso.Abre && !ok) conApps = true
                val despues = when (paso) {
                    is Paso.Abre -> if (ok) p.trasPaso(ahora, ESPERA_ABRIR) else p.quieta()
                    is Paso.Escribe -> if (ahora.vista.elemento(paso.n)?.let(Guardia::esBuscador) == true) p.trasPaso(ahora, ESPERA_BUSCAR) else p.quieta()
                    Paso.Intro -> p.trasPaso(ahora, ESPERA_BUSCAR)
                    is Paso.Pulsa, is Paso.Mantiene, is Paso.Deja, Paso.Atras -> p.trasPaso(ahora, ESPERA_TOCAR)
                    Paso.Baja, Paso.Sube -> p.trasDesplazar(ahora)
                    else -> p.quieta()
                }
                dejada = despues
                val yaEstaba = paso is Paso.Deja && ahora.vista.elemento(paso.n)?.puesto == paso.puesto
                // se guarda lo que sirvió; un paso que no cambió nada no se repite la próxima vez
                if (ok && (paso is Paso.Espera || yaEstaba || despues.firma != ahora.firma)) Recorridos.guarda(ahora.vista, paso)?.let { grabados += it } ?: run { grabable = false }
                if (ok && paso !is Paso.Espera && !yaEstaba && despues.firma == ahora.firma) sinEfecto += ahora.firma to paso
                hechas += dicho(ahora.vista, paso) + permitido + when {
                    yaEstaba -> " -> it already was like that"
                    !ok -> " -> FAILED"
                    paso !is Paso.Espera && despues.firma == ahora.firma -> " -> nothing changed"
                    casilla != null -> despues.vista.elementos.firstOrNull { it.id == casilla.id && it.texto == casilla.texto }?.let { " -> it is ${it.estado}" }.orEmpty()
                    despues.vista.app != ahora.vista.app -> " -> now in ${despues.vista.app}"
                    else -> ""
                }
            }
            return Resultado.Error(s(R.string.a_rendido))
        }

        /**
         * Repite un recorrido guardado sin preguntar al modelo: busca cada cosa por su rótulo en cuanto aparece y la toca.
         * La Guardia mira cada paso igual que con el modelo. Devuelve cuántos pasos dio, [CONTRASENA] si uno era de contraseña
         * o [SIN_IDENTIDAD] si la app pidió huella o PIN y no se pasó (entonces el recorrido no se olvida: no ha fallado él).
         */
        private suspend fun repite(guardado: List<PasoGuardado>): Int {
            for ((i, g) in guardado.withIndex()) {
                if (Guardia.pideIdentidad(mira().vista) && !esperaIdentidad()) return SIN_IDENTIDAD
                var f = mira()
                var e: com.argalla.ordenes.nucleo.Elemento? = null
                if (Recorridos.necesitaElemento(g)) {
                    // hasta 6 s a que aparezca (withTimeout cuenta el tiempo de verdad, también el de leer la pantalla; en las pruebas, el simulado)
                    val hallado = withTimeoutOrNull(6_000) {
                        var foto = f
                        while (true) {
                            Recorridos.busca(foto.vista, g)?.let { return@withTimeoutOrNull foto to it }
                            delay(120)
                            foto = mira()
                        }
                        @Suppress("UNREACHABLE_CODE") null
                    } ?: return i
                    f = hallado.first; e = hallado.second
                }
                val paso = Recorridos.paso(g, e) ?: return i
                when (Guardia.mira(f.vista, paso)) {
                    Guardia.Veredicto.NUNCA -> return CONTRASENA
                    Guardia.Veredicto.CONFIRMAR -> {
                        if (!tarjeta.confirma(pregunta(f.vista, paso))) { if (p.bloqueada()) return BLOQUEADO; throw Parado() }
                        if (p.bloqueada()) return BLOQUEADO
                        // lo mismo que se enseñó, o se deja para el modelo
                        val tras = mira()
                        val otra = e?.let { Recorridos.busca(tras.vista, g) }
                        if (e != null && (otra == null || !mismo(otra, e))) return CAMBIO
                        f = tras; e = otra
                    }
                    Guardia.Veredicto.ADELANTE -> Unit
                }
                tarjeta.progreso(cuenta(f.vista, paso))
                val yaEstaba = paso is Paso.Deja && e?.puesto == paso.puesto
                if (!yaEstaba && !da(f, paso)) return i
                if (paso is Paso.Abre && !cambia(f.vista.app)) { da(f, paso); if (!cambia(f.vista.app)) return i }
                if (e?.puesto != null) cambiados.add("${f.vista.app}/${e.texto}/${e.id}")
                grabados += g
                hechas += dicho(f.vista, paso) + " (repeated from a saved route)"
                // lo justo para que la pantalla reaccione; el siguiente paso espera a que aparezca lo suyo
                delay(if (paso is Paso.Abre) 400 else 180)
            }
            return guardado.size
        }

        /** Tras abrir una app: ¿ha dejado de verse la que había? (hasta 3 s) */
        private suspend fun cambia(antes: String): Boolean {
            repeat(15) { delay(200); if (mira().vista.app != antes) return true }
            return false
        }

        /** La app pide huella, cara o PIN: se avisa y se espera (hasta 2 minutos) a que la pantalla cambie. */
        private suspend fun esperaIdentidad(): Boolean {
            apunta("ESPERA IDENTIDAD", false)
            tarjeta.progreso(s(R.string.a_tu_identidad))
            return withTimeoutOrNull(120_000) {
                while (Guardia.pideIdentidad(mira().vista)) delay(800)
                true
            } ?: false
        }

        private fun numero(paso: Paso) = when (paso) { is Paso.Pulsa -> paso.n; is Paso.Mantiene -> paso.n; is Paso.Deja -> paso.n; is Paso.Escribe -> paso.n; else -> 0 }
        /** El mismo elemento a efectos de tocarlo: tipo, rótulo e identificador (un contador o el estado pueden cambiar). */
        private fun mismo(x: com.argalla.ordenes.nucleo.Elemento, y: com.argalla.ordenes.nucleo.Elemento) =
            x.tipo == y.tipo && x.id == y.id && (x.texto == y.texto || (x.id.isNotEmpty() && x.texto.isNotEmpty() == y.texto.isNotEmpty()))

        /** ¿Se puede dar [paso], confirmado sobre [antes], en [ahora]? Misma app y lo mismo en ese número; para Intro, el mismo campo con el foco. */
        private fun sigueIgual(antes: Foto, ahora: Foto, paso: Paso): Boolean {
            if (antes.vista.app != ahora.vista.app) return paso is Paso.Abre
            if (paso is Paso.Intro) return antes.vista.elementos.firstOrNull { it.enfocado }?.let { f -> ahora.vista.elementos.firstOrNull { it.enfocado }?.let { mismo(f, it) } } == true
            val n = numero(paso)
            if (n <= 0) return true
            val x = antes.vista.elemento(n) ?: return false
            val y = ahora.vista.elemento(n) ?: return false
            return mismo(x, y)
        }

        private fun igual(a: Foto, b: Foto, paso: Paso) = numero(paso).let { a.vista.app == b.vista.app && a.vista.elemento(it) != null && a.vista.elemento(it) == b.vista.elemento(it) }
        private fun rotulo(v: Vista, n: Int) = v.elemento(n)?.let { it.texto.takeIf { _ -> it.tipo != "field" }.orEmpty().ifEmpty { it.pista }.ifEmpty { it.id.replace('_', ' ') } }?.ifEmpty { null } ?: s(R.string.a_sin_nombre)

        private suspend fun da(f: Foto, paso: Paso): Boolean = when (paso) {
            is Paso.Abre -> telefono.abre(paso.app)
            is Paso.Pulsa -> p.toca(f, paso.n)
            is Paso.Deja -> f.vista.elemento(paso.n)?.puesto == paso.puesto || p.toca(f, paso.n)
            is Paso.Mantiene -> p.mantiene(f, paso.n)
            is Paso.Escribe -> { escrito = paso.texto; p.escribe(f, paso.n, paso.texto) }
            Paso.Baja -> p.desplaza(f, true)
            Paso.Sube -> p.desplaza(f, false)
            Paso.Atras -> p.ve("back")
            Paso.Intro -> p.intro()
            Paso.Espera -> { delay(1500); true }
            else -> true
        }

        private fun pregunta(v: Vista, paso: Paso): String {
            val que = when (paso) { is Paso.Abre -> return s(R.string.a_c_abrir, paso.app); Paso.Intro -> "Intro"; else -> rotulo(v, numero(paso)) }
            return if (escrito.isEmpty()) s(R.string.a_c_pulsar, v.app, que) else s(R.string.a_c_escrito, v.app, que, escrito)
        }

        private fun cuenta(v: Vista, paso: Paso) = when (paso) {
            is Paso.Abre -> s(R.string.a_abre, paso.app)
            is Paso.Pulsa, is Paso.Mantiene, is Paso.Deja -> s(R.string.a_pulsa, rotulo(v, numero(paso)).take(60))
            is Paso.Escribe -> s(R.string.a_escribe, paso.texto.take(60))
            Paso.Baja, Paso.Sube -> s(R.string.a_desplaza)
            Paso.Atras -> s(R.string.a_atras)
            Paso.Intro -> s(R.string.a_intro)
            else -> s(R.string.a_pensando)
        }

        private fun dicho(v: Vista, paso: Paso) = when (paso) {
            is Paso.Abre -> "open \"${paso.app}\""
            is Paso.Pulsa -> "tap \"${rotulo(v, paso.n)}\""
            is Paso.Deja -> "${if (paso.puesto) "turn on" else "turn off"} \"${rotulo(v, paso.n)}\""
            is Paso.Mantiene -> "hold \"${rotulo(v, paso.n)}\""
            is Paso.Escribe -> "type \"${paso.texto}\" in \"${rotulo(v, paso.n)}\""
            Paso.Baja -> "scroll down"
            Paso.Sube -> "scroll up"
            Paso.Atras -> "back"
            Paso.Intro -> "enter"
            else -> "wait"
        }
    }
}

/** El mismo resultado, marcado como «leído en una app reservada» si lo fue. */
fun Resultado.conReserva(r: Boolean): Resultado = if (!r) this else when (this) {
    is Resultado.Hecho -> copy(reservado = true)
    is Resultado.Error -> copy(reservado = true)
    else -> this
}
