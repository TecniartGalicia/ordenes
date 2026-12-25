package com.argalla.ordenes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.argalla.ordenes.ejecutar.A_QUIEN
import com.argalla.ordenes.ejecutar.A_ROTULO
import com.argalla.ordenes.ejecutar.Contacto
import com.argalla.ordenes.ejecutar.Resultado
import com.argalla.ordenes.memoria.Clase
import com.argalla.ordenes.memoria.Habitos
import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Atajos
import com.argalla.ordenes.nucleo.Comprobador
import com.argalla.ordenes.nucleo.Contexto
import com.argalla.ordenes.nucleo.Delante
import com.argalla.ordenes.nucleo.Continuacion
import com.argalla.ordenes.nucleo.Guardia
import com.argalla.ordenes.nucleo.Hilo
import com.argalla.ordenes.nucleo.Revision
import com.argalla.ordenes.nucleo.Seguimiento
import com.argalla.ordenes.nucleo.Tiempos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime

enum class Tono { USUARIO, BIEN, MAL }

data class Linea(val id: Int, val texto: String, val tono: Tono, val permiso: String? = null)

/** Lo que espera la app antes de seguir: un dato que falta, una confirmación o elegir un contacto. [pregunta] es lo que se enseña y se dice. */
sealed interface Pendiente {
    val accion: Accion
    val pregunta: String
    data class Dato(override val accion: Accion, val dato: String, override val pregunta: String) : Pendiente
    data class Confirmar(override val accion: Accion, override val pregunta: String) : Pendiente
    /** [dicho] es cómo llamó el usuario a la persona: al elegir, se aprende. [antesDeConfirmar]: se elige antes de enseñar el mensaje o
     *  la llamada para confirmarla; lo elegido vuelve a pasar por Guardia. */
    data class Elegir(override val accion: Accion, val opciones: List<Contacto>, val dicho: String?, override val pregunta: String, val antesDeConfirmar: Boolean = false) : Pendiente
    data class Quien(override val accion: Accion, val dicho: String, val clase: Clase, override val pregunta: String) : Pendiente
}

/** Quién da una orden: el perfil de su memoria y si es una voz conocida (escribir cuenta como el dueño, con el teléfono en la mano). */
data class Quien(val perfil: String, val conocida: Boolean)

/** Lo que se le pide al [Entorno] que haga: la acción ya decidida y desde dónde. */
/** [hilo]: lo hablado antes de esta orden, para que el agente entienda a qué se refiere. */
data class Encargo(val accion: Accion, val orden: String, val hechas: List<String>, val aqui: Boolean, val enBurbuja: Boolean, val reservado: Boolean, val hilo: String = "")

/**
 * Todo lo que la conversación necesita del resto de la app. Adaptadores: el de [Sesion] (Android: modelo, ejecutor, búsqueda,
 * agente, avisos) y uno de guion en las pruebas.
 */
interface Entorno {
    /** Las acciones que entiende el modelo pequeño y cuánto tardó. */
    suspend fun entiende(orden: String): Pair<List<Accion>, Long>
    /** Hace una acción ya decidida (por el Ejecutor, la búsqueda o el agente). */
    suspend fun hace(e: Encargo): Resultado
    fun buscaContactos(texto: String): List<Contacto>
    /** La app de delante; null sin permiso de accesibilidad. */
    fun delante(): Delante?
    fun queTocaria(objetivo: String): String?
    fun esTelefonoDelante(): Boolean
    /** null: falta el permiso de avisos. Si no, el último aviso al que se puede responder (clave y de quién), o ninguno. */
    fun paraResponder(): Respondible?
    fun hayBusquedaEn(app: String): Boolean
    fun hayHallazgosEn(app: String): Boolean
    fun textoHallado(cual: Int): String?
    fun texto(id: Int, vararg a: Any): String
    /** [reservado]: viene de una app reservada y no se apunta (lo aplica el registro). */
    fun apunta(tipo: String, texto: String, reservado: Boolean = false)
    /** Milisegundos de un reloj que solo avanza. */
    fun ahora(): Long
    fun hoy(): LocalDateTime
    /** Quién decide cada orden: el modelo pequeño o el agente. null: este teléfono no tiene agente y todo lo hace el pequeño. */
    fun reflejo(): com.argalla.ordenes.nucleo.Reflejo? = null
    /** [dicho] como una orden completa, con lo hablado en [hilo] (lo hace el modelo grande). null: no hay modelo grande o no sirvió. */
    suspend fun reformula(hilo: String, dicho: String): String? = null
}

/** El aviso al que se respondería: [clave] lo identifica, [de] es quien lo mandó. [hay] false: no hay ninguno con respuesta. */
data class Respondible(val hay: Boolean, val clave: String = "", val de: String = "", val reservada: Boolean = false)

/** Lo que la [Conversacion] le cuenta a quien la usa (la voz, la burbuja). */
interface Oyente {
    /** Se ha añadido una línea a la conversación. */
    fun dijo(tono: Tono) {}
    /** Ha terminado de atender la orden (hecha, preguntando o fallida): es el momento de contestar en voz alta. */
    fun acabo() {}
}

/** «no era eso, quería…»: lo que queda tras quitarlo es la orden buena. */
private val RELLENO = Regex("^(eso|esto|that|this)?[,.]?\\s*((yo )?(quer[ií]a|quiero|i want(ed)?)\\b[,.]?)?\\s*", RegexOption.IGNORE_CASE)

/** «No, …», «quería decir …»: lo que sigue es lo que se quería en la orden anterior. */
private val CORRIGE = Regex("^(no,? (era|quer[ií]a decir|quer[ií]a|me refer[ií]a a)|quer[ií]a decir|me refer[ií]a a|lo que quer[ií]a era|no,(?!\\s*(?:gracias|thanks|thank you|nada)\\b)|no,? i meant|i meant|not that,?|that's not what i meant,?)\\s*", RegexOption.IGNORE_CASE)

private val SIES = setOf("si", "vale", "ok", "hazlo", "si hazlo", "envialo", "claro", "adelante", "yes", "yes do it", "sure", "do it", "send it")
private val NOES = setOf("no", "cancela", "cancelar", "cancelalo", "dejalo", "nada", "olvidalo", "cancel", "never mind", "forget it", "stop")

/** Acciones que solo existen con una app delante: las decide [Contexto], no el modelo. */
private val DE_PANTALLA = setOf("find_on_screen", "open_found")

/** El perfil de una voz que no se reconoce. */
const val NADIE_PERFIL = "_nadie"

/** Cómo se presenta a la persona al elegir: «el contacto es Jime», «es Jime», «me refiero a Jime». */
private val PRESENTA = Regex("^((el|la) (contacto|persona) (es|se llama)|es|es el|es la|me refiero a|me referia a|quiero decir|a|al|it s|its|i mean)\\s+")

/** Cuántas personas se ofrecen para elegir. */
private const val OFRECIDOS = 5

/** El nombre de la persona elegida, para enseñarlo al confirmar (el dato a quién ya es su número). */
const val A_NOMBRE = "_nombre"

/** Lo que tarda en caducar una pregunta sin contestar o una orden que se puede corregir. */
private const val CADUCA_MS = 120_000L

/**
 * La conversación con el teléfono: recibe órdenes, pregunta lo que falta, confirma lo delicado, las hace, aprende las
 * correcciones y propone rutinas y sugerencias. No sabe de Android: todo lo de fuera entra por el [Entorno], y quién habla y
 * desde dónde llega con cada orden. Su estado es de Compose para que las pantallas lo pinten tal cual.
 */
class Conversacion(
    private val entorno: Entorno,
    private val memorias: (String) -> Memoria,
    private val ambito: CoroutineScope,
    private val oyente: Oyente,
) {
    // ---------- lo que se ve ----------
    val lineas = mutableStateListOf<Linea>()
    var ocupado by mutableStateOf(false); private set
    var puedeCorregir by mutableStateOf(false); private set
    var rutinaPropuesta by mutableStateOf<List<Accion>?>(null); private set
    var sugerencia by mutableStateOf<Accion?>(null); private set
    private var pendienteEstado by mutableStateOf<Pendiente?>(null)
    var pendiente: Pendiente?
        get() = pendienteEstado
        private set(value) {
            if (value != null && value != pendienteEstado && !desconocido) hilo.asistente(value.pregunta, entorno.ahora(), reservado)
            if (value != null && value != pendienteEstado) entorno.apunta(
                "PREGUNTA",
                when (value) { is Pendiente.Confirmar -> "confirmar: " + value.pregunta; is Pendiente.Elegir -> value.pregunta + ": " + value.opciones.joinToString { it.nombre }; else -> value.pregunta },
                reservado,
            )
            if (value != null) { pendienteDesde = entorno.ahora(); if (value != pendienteEstado) duenoPendiente = quien }
            pendienteEstado = value
        }

    /** Cuándo se hizo la última acción: si justo después se sale de la app, la burbuja la acompaña. */
    @Volatile var ultimaAccion = 0L; private set

    /** Lo leído en esta orden es de una app reservada: no se apunta nada de ella (lo aplica el registro). */
    var reservado = false; private set

    /** El número que llevará la próxima línea: quien quiera «lo dicho desde ahora» lo filtra por número, que no cambia al recortar. */
    val siguienteLinea get() = n

    /** Se está corrigiendo una orden y aún no se ha hecho nada: la voz vuelve a escuchar. */
    val esperaCorreccion get() = corrigiendo != null && pendiente == null && ejecutadas.isEmpty()

    /** La orden ha salido y no queda nada por preguntar: se puede seguir hablando sin repetir el gesto (plan de conversación, E4). */
    val puedeSeguir get() = pendiente == null && Seguimiento.vale(logradas)

    // ---------- quién y dónde ----------
    private var quien = Quien(Memoria.DUENO, true)
    private val desconocido get() = !quien.conocida
    /** La memoria de quien habla ahora. Es la que usan el Ejecutor y el agente durante la orden. */
    val memoria: Memoria get() = memorias(quien.perfil)
    /** La orden vino de la burbuja con una app delante (no la pantalla de inicio): se entiende sobre esa app. */
    private var aqui = false
    private var enBurbuja = false
    private var appDelante = ""

    // ---------- la orden en curso ----------
    private var pendienteDesde = 0L
    /** Quién pidió lo que está pendiente: lo contesta esa persona (o los botones, o el teclado, que son del dueño) y se hace con su memoria. */
    private var duenoPendiente = Quien(Memoria.DUENO, true)
    /** Quién pidió la rutina propuesta: se guarda en su memoria. */
    private var perfilRutina = Memoria.DUENO
    private var trabajo: Job? = null
    private var cola = ArrayDeque<Accion>()
    private var orden = ""
    /** La orden tal como se dijo, sin las respuestas que se le añadan después. */
    private var ordenDicha = ""
    private val hechas = ArrayList<String>()
    private val ejecutadas = ArrayList<Accion>()
    /** Todo lo que ha salido bien, también lo que no se guarda ni sirve para corregir (buscar en la pantalla, abrir lo encontrado). */
    private val logradas = ArrayList<Accion>()
    /** Acciones que no salen de la orden (rutinas, sugerencias, correcciones, las de pantalla): no pasan por el Comprobador, sí por Guardia. */
    private val confiadas = ArrayList<Accion>()
    /** Lo dicho describe las acciones de esta orden (no es el nombre de una rutina, ni una orden mal entendida ya corregida, ni una sugerencia). */
    private var ordenDescribe = true
    /** Se dijo que no a una parte de la orden: lo hecho no es «la orden buena» entera y no se aprende como corrección. */
    private var cancelada = false
    private var n = 0
    /** La persona elegida para algo que aún hay que confirmar: el apodo se aprende con el «sí», no antes. */
    private var porAprender: Pair<String, Contacto>? = null

    // ---------- el hilo ----------
    /** Lo hablado en los últimos minutos (plan de conversación, A1). Solo en memoria. */
    private val hilo = Hilo()
    /** El hilo tal como estaba justo antes de la orden en curso: lo que se manda al reformulador y al agente. */
    private var hiloPrevio = ""
    /** Algo del hilo previo venía de una app reservada: lo que lo use no se apunta. */
    private var hiloReservado = false

    /** Se empieza de cero, sin nada hablado antes (cada tarea del examen). */
    fun olvidaHilo() { hilo.olvida(); hiloPrevio = ""; hiloReservado = false }

    // ---------- correcciones ----------
    private var ultimaOrden: String? = null
    private var ultimaHora = 0L
    /** La orden que se está corrigiendo: la próxima que salga bien se guarda como la buena para ella. */
    private var corrigiendo: String? = null
    /** Lo que se hizo con la orden que se está corrigiendo, para apuntar el fallo. null: no se apunta (era sobre una app reservada). */
    private var hizoMal: List<Accion>? = null
    /** Hasta cuándo vale la corrección en curso: pasado ese rato, la orden que llegue ya no es «lo que se quería». */
    private var corrigeHasta = 0L
    private var ultimaHecha: List<Accion> = emptyList()
    private var ultimaReservada = false
    /** Sin los datos internos («_rotulo», «_aviso»), que son texto de la pantalla o de otra app. */
    private fun sinInternos(l: List<Accion>) = l.map { a -> Accion(a.nombre, a.datos.filterKeys { !it.startsWith("_") }) }

    private fun s(id: Int, vararg a: Any) = entorno.texto(id, *a)

    fun di(t: String, tono: Tono, permiso: String? = null) {
        entorno.apunta(when (tono) { Tono.USUARIO -> "PIDE"; Tono.BIEN -> "RESPONDE"; Tono.MAL -> "FALLA" }, t + (permiso?.let { "  (falta permiso: $it)" } ?: ""), reservado && tono != Tono.USUARIO)
        // lo que habla una voz desconocida (y lo que se le contesta) no es parte de la conversación con el dueño
        if (!desconocido) { if (tono == Tono.USUARIO) hilo.dueno(t, appDelante, entorno.ahora(), reservado) else hilo.asistente(t, entorno.ahora(), reservado) }
        lineas += Linea(n++, t.replaceFirstChar(Char::uppercaseChar), tono, permiso)
        oyente.dijo(tono)
    }

    /** La conversación a la vista no crece sin fin: dura lo que la app. */
    private fun recorta() { if (lineas.size > 300) lineas.removeRange(0, lineas.size - 150) }

    /**
     * Una orden nueva, o la respuesta a lo que se preguntó. [quien]: quién la da. [enBurbuja]: se dijo a la burbuja (con lo que haya
     * delante). [alAgente]: va derecha al agente (pruebas).
     */
    fun recibe(t: String, quien: Quien, enBurbuja: Boolean = false, alAgente: Boolean = false) {
        val texto = t.trim()
        if (texto.isEmpty() || ocupado) return
        recorta()
        val antes = this.quien
        this.quien = quien
        this.enBurbuja = enBurbuja
        // con otra app delante (no la pantalla de inicio), la orden dicha a la burbuja puede hablar de lo que se ve
        val delante = entorno.delante()
        aqui = enBurbuja && delante != null && !delante.inicio
        appDelante = if (aqui) delante!!.app else ""
        // lo reservado no se pierde al contestar desde otro sitio (un «sí» dicho en la app sigue siendo de la orden del banco)
        val reservadaDelante = aqui && delante!!.reservada
        reservado = reservado || reservadaDelante
        // una pregunta que lleva minutos sin contestar ya no espera respuesta: un «vale» suelto no puede enviar nada
        if (pendiente != null && entorno.ahora() - pendienteDesde > CADUCA_MS) { pendiente = null; cola.clear(); confiadas.clear() }
        // lo hablado hasta ahora, sin esta frase: si es una orden nueva, es su hilo previo
        val previo = hilo.comoTexto(entorno.ahora())
        val previoReservado = hilo.reservado(entorno.ahora())
        di(texto, Tono.USUARIO)
        val p = pendiente
        val corto = Comprobador.llano(texto)
        // Una corrección va antes que cualquier pregunta pendiente: «no, quería decir…» no es la respuesta a «¿Cómo se llama?»
        var texto2 = texto
        val corrige = if (desconocido) null else CORRIGE.find(texto)?.let { m ->
            val objetivo = if (p != null) ordenDicha else ultimaOrden?.takeIf { entorno.ahora() - ultimaHora < CADUCA_MS }
            objetivo?.also { texto2 = RELLENO.replace(texto.substring(m.range.last + 1).trim(), "").trim() }
        }
        // lo que se hizo (o se iba a hacer) con la orden que se corrige; nada si era sobre una app reservada
        val malHecho = if (corrige == null) null else if (p != null) sinInternos(listOf(p.accion)).takeIf { !reservado } else ultimaHecha.takeIf { !ultimaReservada }
        if (corrige == null && p != null) {
            // cancelar lo puede cualquiera; contestar, solo quien lo pidió (o el dueño desde el teclado)
            if (corto in NOES) {
                // cancelar lo puede cualquiera; si no lo pidió él, se cancela también lo que quedaba de esa orden
                if (quien.perfil != duenoPendiente.perfil) { cola.clear(); confiadas.clear() }
                this.quien = duenoPendiente; return descarta()
            }
            if (quien.perfil != duenoPendiente.perfil && quien.conocida && quien.perfil != Memoria.DUENO) {
                di(s(R.string.otra_voz), Tono.MAL); this.quien = antes; return oyente.acabo()
            }
            // una voz desconocida no contesta a lo que preguntó lo delicado de otro (elegir contacto, decir quién es, dar un dato, confirmar)
            if (desconocido && (p is Pendiente.Confirmar || Guardia.accion(p.accion, vozConocida = false) is Guardia.Decision.VozDesconocida)) {
                di(s(R.string.voz_no_reconocida), Tono.MAL); this.quien = antes; return oyente.acabo()
            }
            // a partir de aquí se contesta a lo pendiente: se sigue con la memoria de quien lo pidió
            this.quien = duenoPendiente
            if (p is Pendiente.Confirmar && corto in SIES) return confirma()
            if (p is Pendiente.Elegir) eligeDicho(p.opciones, corto)?.let { return elige(it) }
            if (p is Pendiente.Quien && texto.split(' ').size <= 6) return contestaQuien(p, texto)
            if (p is Pendiente.Dato && esRespuesta(p, texto)) {
                pendiente = null
                orden = "$orden $texto"
                // a «¿A quién?» se contesta «a Jimena»: la persona es «Jimena»
                val valor = if (p.dato == "to" || p.dato == "contact") texto.replace(Regex("^(a|al|para|to)\\s+", RegexOption.IGNORE_CASE), "") else texto
                cola.addFirst(Accion(p.accion.nombre, p.accion.datos + (p.dato to valor)))
                return sigue()
            }
        }
        empiezaOrden()
        reservado = reservadaDelante
        // una voz desconocida no usa lo hablado con el dueño
        hiloPrevio = if (desconocido) "" else previo
        hiloReservado = !desconocido && previoReservado
        if (corrige != null) {
            corrigiendo = corrige
            hizoMal = malHecho
            corrigeHasta = entorno.ahora() + CADUCA_MS
            if (texto2.isEmpty()) { di(s(R.string.dime_que_querias), Tono.BIEN); return oyente.acabo() }
        }
        orden = texto2
        ordenDicha = texto2
        if (alAgente) { cola.add(Accion("screen_task")); confiadas += cola.last(); return sigue() }
        ocupado = true
        trabajo = ambito.launch {
            try {
                // una rutina por su nombre («buenas noches»): sus acciones, tal cual se guardaron
                memoria.rutina(orden)?.let { r -> ordenDescribe = false; entorno.apunta("RUTINA", "«$orden»: " + r.joinToString(" + ") { describeAccion(it) }); confiadas += r; cola.addAll(r); ocupado = false; return@launch sigue() }
                // «apágalo», «ábrelas», «el contacto es Jime»: el modelo grande la completa con lo hablado y sigue como una orden normal
                reformulaSiSigue()
                // si esta orden se corrigió alguna vez, se usa lo aprendido y no se pregunta al modelo. Sus datos salen de la orden buena,
                // no de esta: el Comprobador las vaciaría. Pasan como confiadas (Guardia las mira igual)
                val aprendida = memoria.correccion(orden)
                // «apaga el internet», «¿qué versión de Android tengo?»: frases fijas que no necesitan modelo (lo aprendido manda)
                val atajo = if (aprendida == null) Atajos.de(orden) else null
                val corregida = (aprendida ?: atajo)?.also { confiadas += it; ordenDescribe = false }
                val (dichas, ms) = corregida?.let { it to 0L } ?: entorno.entiende(orden)
                // «¿ves lo que tengo abierto?» desde la app (sin burbuja): se lee la app de detrás; con la burbuja lo decide Contexto
                val verDetras = corregida == null && !aqui && Contexto.esVerPantalla(orden)
                val entendidas = if (corregida == null && Contexto.esRelleno(orden)) listOf(Accion("chat"))
                    else if (verDetras) listOf(Accion("read_screen"))
                    else if (corregida != null || dichas.size > 1) dichas else dichas.map { a ->
                    val k = if ("time" in a.datos) "time" else "when"
                    a[k]?.let { Accion(a.nombre, a.datos + (k to Tiempos.completa(orden, it, a["title"] ?: a["label"].orEmpty()))) } ?: a
                }
                val acciones = if (!aqui) entendidas else Contexto.encamina(orden, entendidas, entorno.hayBusquedaEn(appDelante), entorno.hayHallazgosEn(appDelante)).also { l ->
                    if (l != entendidas) {
                        entorno.apunta("CONTEXTO", "con una app delante: " + entendidas.joinToString(" + ") { describeAccion(it) }.ifEmpty { "(nada)" } + " → " + l.joinToString(" + ") { describeAccion(it) }, reservado)
                        // no salen del modelo ni llevan datos suyos: no hay nada que comprobarles
                        confiadas += l.filter { it.nombre in DE_PANTALLA }
                    }
                }
                entorno.apunta(if (atajo != null) "ATAJO" else if (ms == 0L) "MEMORIA" else "MODELO", (if (atajo != null) "" else if (ms == 0L) "corrección aprendida: " else "$ms ms: ") + acciones.joinToString(" + ") { describeAccion(it) }, reservado)
                // El modelo pequeño solo hace lo que es claramente suyo; lo demás lo decide el agente con la pantalla delante.
                // Lo aprendido, las búsquedas en la pantalla y leer la app de detrás no pasan por aquí
                val reflejo = if (corregida != null || verDetras || acciones.any { it.nombre in DE_PANTALLA }) null else entorno.reflejo()
                val decididas = when (val d = reflejo?.decide(orden, entendidas)) {
                    is com.argalla.ordenes.nucleo.Reflejo.Decision.Cabeza -> {
                        entorno.apunta("REFLEJO", "al agente (${d.motivo})", reservado)
                        listOf(Accion("screen_task")).also { confiadas += it }
                    }
                    else -> acciones
                }
                if (decididas.isEmpty()) di(s(R.string.no_entiendo), Tono.MAL)
                cola.addAll(decididas.take(5))
            } catch (e: CancellationException) { throw e } catch (e: Exception) { di(s(R.string.modelo_error, e.message.orEmpty()), Tono.MAL) }
            ocupado = false
            sigue()
        }
    }

    /**
     * Si la orden sigue a lo anterior y no se entiende sola, se cambia por la orden completa que dice el modelo grande. No con «ver la
     * pantalla» (eso ya es sobre lo de delante) ni con una búsqueda abierta en la app («el siguiente», «ábrelo» son de esa búsqueda).
     */
    private suspend fun reformulaSiSigue() {
        if (hiloPrevio.isEmpty() || !Continuacion.es(orden) || Contexto.esVerPantalla(orden) || (aqui && entorno.hayBusquedaEn(appDelante))) return
        val t = entorno.ahora()
        val nueva = entorno.reformula(hiloPrevio, orden)?.takeIf { Comprobador.llano(it).isNotEmpty() && Comprobador.llano(it) != Comprobador.llano(orden) } ?: return
        entorno.apunta("REFORMULA", "«$orden» → «$nueva» (${entorno.ahora() - t} ms)", reservado || hiloReservado)
        orden = nueva
        ordenDicha = nueva
        // la orden nueva puede llevar lo leído en una app reservada («manda a mamá que tengo 3.240 €»): desde aquí no se apunta nada de ella
        if (hiloReservado) reservado = true
    }

    /** Lo de una orden nueva: se olvida lo pendiente de la anterior. */
    private fun empiezaOrden() {
        pendiente = null
        porAprender = null
        cola.clear(); confiadas.clear(); hechas.clear(); ejecutadas.clear(); logradas.clear()
        cancelada = false
        ordenDescribe = true
        puedeCorregir = false
        rutinaPropuesta = null
        sugerencia = null
    }

    /**
     * Lo que dice Guardia de una acción. Para «pulsa» y «ábrelo» le pasa lo que se tocaría de verdad; si hay que confirmar, devuelve
     * también la acción tal como se hará (con el aviso al que se responde o el rótulo aceptado) y el texto que se enseña.
     */
    private fun decide(a: Accion): Pair<Guardia.Decision, Pendiente.Confirmar?> {
        // sin permiso de accesibilidad no se puede pulsar nada: sigue y quien lo haga pedirá el permiso
        if (a.nombre in setOf("press", "open_found") && entorno.delante() == null) return Guardia.accion(a, !desconocido, "", false).let { if (it is Guardia.Decision.VozDesconocida) it to null else Guardia.Decision.Adelante to null }
        val tocaria = when (a.nombre) {
            "press" -> entorno.queTocaria(a["target"].orEmpty())
            "open_found" -> entorno.textoHallado(Contexto.cual(orden))
            else -> null
        }
        // se ha leído algo de la pantalla: si es de una app reservada, desde aquí no se apunta nada de esta orden
        if (tocaria != null && entorno.delante()?.reservada == true) reservado = true
        val d = Guardia.accion(a, !desconocido, tocaria, tocaria != null && entorno.esTelefonoDelante())
        // «pulsa» va siempre con el rótulo que se juzgó, para que no se pulse otra cosa
        if (d is Guardia.Decision.Adelante && a.nombre == "press" && tocaria != null) return d to Pendiente.Confirmar(Accion(a.nombre, a.datos + (A_ROTULO to tocaria)), "")
        if (d !is Guardia.Decision.Confirmar) return d to null
        val conf = when (val m = d.motivo) {
            is Guardia.Motivo.Mensaje -> Pendiente.Confirmar(a, s(R.string.c_mensaje, a[A_NOMBRE] ?: aQuien(m.a), m.texto))
            is Guardia.Motivo.Correo -> Pendiente.Confirmar(a, s(R.string.c_correo, m.a, m.cuerpo))
            is Guardia.Motivo.Llamada -> Pendiente.Confirmar(a, s(R.string.c_llamar, a[A_NOMBRE] ?: aQuien(m.a)))
            is Guardia.Motivo.Borrado -> Pendiente.Confirmar(a, s(R.string.c_borrar, m.que))
            // sin el permiso de avisos no hay a quién enseñar: sigue, y el Ejecutor pide el permiso (no responde a nadie)
            is Guardia.Motivo.Respuesta -> when (val r = entorno.paraResponder()) {
                null -> return Guardia.Decision.Adelante to null
                else -> if (!r.hay) null else {
                    if (r.reservada) reservado = true
                    Pendiente.Confirmar(Accion(a.nombre, a.datos + (A_QUIEN to r.clave)), s(R.string.c_responder, r.de, m.texto))
                }
            }
            is Guardia.Motivo.Pulsacion -> Pendiente.Confirmar(Accion(a.nombre, a.datos + (A_ROTULO to m.rotulo)), s(R.string.a_c_pulsar, entorno.delante()?.app.orEmpty(), m.rotulo.take(80)))
        }
        return d to conf
    }

    /** Corta lo que se esté haciendo y olvida lo que quedaba por preguntar: se esconde la burbuja o se apaga la pantalla. */
    fun abandona() {
        trabajo?.cancel(); trabajo = null
        ocupado = false
        pendiente = null; porAprender = null; cola.clear(); confiadas.clear()
    }

    /** [decidida]: una acción que ya pasó por Guardia (confirmada, o con el contacto o el sitio que faltaba): se hace tal cual. */
    private fun sigue(decidida: Accion? = null) {
        trabajo = ambito.launch {
            ocupado = true
            var lista = decidida
            while (cola.isNotEmpty() || lista != null) {
                val a = lista ?: run {
                    val siguiente = cola.removeFirst()
                    val revisada = if (confiadas.remove(siguiente)) siguiente else when (val r = Comprobador.revisa(orden, siguiente)) {
                        is Revision.Desconocida -> { entorno.apunta("COMPROBADOR", "acción desconocida: ${r.nombre}", reservado); di(s(R.string.no_entiendo), Tono.MAL); continue }
                        is Revision.Falta -> {
                            entorno.apunta("COMPROBADOR", "falta «${r.dato}» en ${describeAccion(r.accion)}" + quitados(siguiente, r.accion), reservado)
                            pendiente = Pendiente.Dato(r.accion, r.dato, pregunta(r.accion.nombre, r.dato)); break
                        }
                        is Revision.Lista -> { quitados(siguiente, r.accion).takeIf { it.isNotEmpty() }?.let { entorno.apunta("COMPROBADOR", describeAccion(r.accion) + it, reservado) }; r.accion }
                    }
                    // con varias personas que se llaman así, primero cuál; con una que solo se parece, se confirma con su nombre de verdad
                    val (conPersona, elegir) = persona(revisada)
                    if (elegir != null) { di(s(R.string.varios_contactos, elegir.dicho.orEmpty()), Tono.BIEN); pendiente = elegir; break }
                    val (d, conf) = decide(conPersona)
                    when (d) {
                        Guardia.Decision.VozDesconocida -> { di(s(R.string.voz_no_reconocida), Tono.MAL); continue }
                        is Guardia.Decision.Confirmar -> {
                            // responder sin ningún aviso al que responder: no hay nada que confirmar
                            if (conf == null) { di(s(R.string.sin_mensaje_que_responder), Tono.MAL); continue }
                            pendiente = conf; break
                        }
                        Guardia.Decision.Adelante -> conf?.accion ?: conPersona
                    }
                }
                lista = null
                entorno.apunta("HACE", describeAccion(a), reservado)
                if (!desconocido) hilo.hizo(describeAccion(a), entorno.ahora(), reservado)
                ultimaAccion = entorno.ahora()
                val res = try {
                    entorno.hace(Encargo(a, if (ordenDescribe && orden.isNotBlank()) orden else describeAccion(a), hechas.toList(), aqui, enBurbuja, reservado || hiloReservado, hiloPrevio))
                } catch (e: CancellationException) { throw e } catch (e: Exception) { Resultado.Error(s(R.string.no_se_pudo)) }
                ultimaAccion = entorno.ahora()
                if (res is Resultado.Hecho) logradas += a
                // lo que se leyó en una app reservada se enseña, pero desde aquí ya no se apunta nada de esta orden
                if ((res as? Resultado.Hecho)?.reservado == true || (res as? Resultado.Error)?.reservado == true) reservado = true
                when (res) {
                    is Resultado.EnPantalla -> Unit
                    // lo que se busca o se abre en una pantalla no es una costumbre ni sirve para corregir: no se guarda
                    is Resultado.Hecho -> if (a.nombre == "find_on_screen" && res.vacio && !a["web"].isNullOrBlank()) {
                        corrigiendo = null
                        di(s(R.string.b_a_internet), Tono.BIEN)
                        cola.addFirst(Accion("web_search", mapOf("query" to a["web"]!!))); confiadas += cola.first()
                    } else if (a.nombre in DE_PANTALLA) { corrigiendo = null; di(res.texto, Tono.BIEN) } else {
                        val limpia = Accion(a.nombre, a.datos.filterKeys { !it.startsWith("_") })
                        hechas += limpia.nombre + limpia.datos.values.joinToString(prefix = " "); ejecutadas += limpia
                        // lo de una app reservada no se guarda en la memoria: ni el texto ni los datos de la acción
                        if (!desconocido && !reservado) memoria.anotaHecho(limpia, res.texto)
                        di(res.texto, Tono.BIEN)
                    }
                    is Resultado.Quien -> pendiente = Pendiente.Quien(a, res.dicho, res.clase, res.texto)
                    is Resultado.Error -> di(res.texto, Tono.MAL)
                    is Resultado.Permiso -> di(res.texto, Tono.MAL, res.cual)
                    is Resultado.Elige -> { di(res.texto, Tono.BIEN); pendiente = Pendiente.Elegir(a, res.opciones, a["contact"] ?: a["to"], s(R.string.cual)) }
                }
                if (pendiente != null) break
                if (cola.isNotEmpty()) delay(900)
            }
            ocupado = false
            if (pendiente == null && cola.isEmpty()) cierraOrden()
            oyente.acabo()
        }
    }

    /** Al terminar una orden: si se estaba corrigiendo otra, se aprende; y queda como la última, por si hay que corregirla. */
    private fun cierraOrden() {
        if (desconocido) return
        if (ejecutadas.isEmpty()) {
            // No se hizo nada. Si era la orden buena de una corrección, esa corrección se acaba aquí: la siguiente orden no es «lo que
            // se quería». Y un «no, quería decir…» que llegue ahora es de esta orden, no de la última que salió bien.
            corrigiendo = null; hizoMal = null
            if (!cancelada && ordenDicha.isNotBlank()) { ultimaOrden = ordenDicha; ultimaHecha = emptyList(); ultimaReservada = reservado; ultimaHora = entorno.ahora() }
            return
        }
        // sin [hizoMal] la orden corregida era sobre una app reservada: ni se aprende ni se apunta
        val hecho = hizoMal
        corrigiendo?.takeIf { !cancelada && !reservado && hecho != null && entorno.ahora() <= corrigeHasta }?.let { mal ->
            memoria.aprendeCorreccion(mal, ejecutadas.toList(), "«$mal» → «$ordenDicha»")
            memoria.apuntaFallo(com.argalla.ordenes.nucleo.Fallo(mal, hecho.orEmpty(), ordenDicha, sinInternos(ejecutadas)))
            di(s(R.string.apuntada_correccion, mal), Tono.BIEN)
        }
        corrigiendo = null
        hizoMal = null
        ultimaHecha = sinInternos(ejecutadas)
        ultimaReservada = reservado
        ultimaOrden = ordenDicha
        ultimaHora = entorno.ahora()
        puedeCorregir = true
        perfilRutina = quien.perfil
        rutinaPropuesta = Habitos.rutinaPropuesta(memoria.historial(), entorno.hoy(), memoria.rutinasVistas())
    }

    /** Para el registro: sin los datos internos («_rotulo», «_aviso»), que son texto de la pantalla o de otra app. */
    private fun describeAccion(a: Accion) = a.datos.filterKeys { !it.startsWith("_") }.let { d -> a.nombre + if (d.isEmpty()) "" else d.entries.joinToString(", ", " {", "}") { "${it.key}: ${it.value}" } }

    /** Lo que el Comprobador ha quitado porque no estaba en la orden («Carla» → «Carabela»). */
    private fun quitados(antes: Accion, despues: Accion) = (antes.datos.keys - despues.datos.keys).takeIf { it.isNotEmpty() }
        ?.joinToString(", ", "  (quitado por no estar en la orden: ", ")") { "$it: ${antes.datos[it]}" }.orEmpty()

    /** Cómo se dice una acción del historial: el texto con que se contestó la última vez. */
    /** De quién es lo que se enseña ahora (la rutina propuesta, o la sugerencia, que es del dueño). */
    private val memoriaVista get() = memorias(if (rutinaPropuesta != null) perfilRutina else Memoria.DUENO)
    fun describe(a: Accion): String = memoriaVista.historial().lastOrNull { Habitos.firma(it.accion) == Habitos.firma(a) }?.texto?.ifEmpty { null } ?: a.nombre

    fun guardaRutina(nombre: String) {
        val l = rutinaPropuesta ?: return
        val m = memorias(perfilRutina)
        val ver = "«${nombre.trim()}»: " + l.joinToString(" · ") { describe(it).trimEnd('.') }
        rutinaPropuesta = null
        m.guardaRutina(nombre, l, ver)
        di(s(R.string.rutina_guardada, nombre.trim()), Tono.BIEN)
    }

    fun rechazaRutina() { rutinaPropuesta?.let(memorias(perfilRutina)::rechazaRutina); rutinaPropuesta = null }

    /** Lo que se suele hacer a esta hora y hoy no se ha hecho. Solo se propone, y es del dueño (quien abre la app). No cambia quién habla. */
    fun miraSugerencia(dueno: Quien) {
        if (ocupado || pendiente != null) return
        val m = memorias(dueno.perfil)
        val ahora = entorno.hoy()
        sugerencia = Habitos.sugerencia(m.historial(), ahora, m.sugerenciasRechazadasHoy(ahora.toLocalDate().toString()))
    }

    fun aceptaSugerencia(dueno: Quien) {
        val a = sugerencia ?: return
        sugerencia = null
        quien = dueno
        aqui = false; enBurbuja = false; reservado = false
        di(describe(a), Tono.USUARIO)
        orden = describeAccion(a); ordenDicha = ""
        empiezaOrden()
        ordenDescribe = false
        confiadas += a; cola.add(a); sigue()
    }

    fun rechazaSugerencia() { sugerencia?.let { memorias(Memoria.DUENO).rechazaSugerencia(entorno.hoy().toLocalDate().toString(), it) }; sugerencia = null }

    /** El botón «No era esto»: la siguiente orden es lo que se quería. */
    fun noEraEsto() {
        val u = ultimaOrden ?: return
        corrigiendo = u
        corrigeHasta = entorno.ahora() + CADUCA_MS
        // el fallo se apunta ya, aunque luego no se diga qué se quería; al corregirlo se completa
        hizoMal = ultimaHecha.takeIf { !ultimaReservada }
        hizoMal?.let { memoria.apuntaFallo(com.argalla.ordenes.nucleo.Fallo(u, it, "", emptyList())) }
        puedeCorregir = false
        di(s(R.string.dime_que_querias), Tono.BIEN)
    }

    private fun contestaQuien(p: Pendiente.Quien, texto: String) {
        when (p.clase) {
            Clase.PERSONA -> {
                val l = entorno.buscaContactos(texto)
                when (l.size) {
                    0 -> { di(s(R.string.sin_contacto, texto), Tono.MAL); oyente.acabo() }
                    1 -> { pendiente = null; apuntaPersona(p.dicho, l[0]); sigue(p.accion) }
                    else -> { pendiente = Pendiente.Elegir(p.accion, l.take(OFRECIDOS), p.dicho, s(R.string.cual)); di(s(R.string.varios_contactos, texto), Tono.BIEN); oyente.acabo() }
                }
            }
            else -> {
                pendiente = null
                memoria.aprendePalabra(Clase.SITIO, p.dicho, texto, "${p.dicho} → $texto")
                di(s(R.string.apuntado, p.dicho, texto), Tono.BIEN)
                sigue(p.accion)
            }
        }
    }

    private fun apuntaPersona(dicho: String, c: Contacto) {
        // si lo dicho ya es el nombre del contacto, no hay nada que aprender
        if (Comprobador.llano(dicho) == Comprobador.llano(c.nombre)) return
        memoria.aprendePalabra(Clase.PERSONA, dicho, "${c.nombre}\u001F${c.telefono}", "$dicho → ${c.nombre} · ${c.telefono}")
        di(s(R.string.apuntado, dicho, c.nombre), Tono.BIEN)
    }

    /** El botón «Sí, hazlo» (o un «sí» de una voz conocida). */
    /** El botón «Sí, hazlo» (o un «sí» de quien lo pidió): se hace con la memoria de quien lo pidió. */
    fun confirma() { (pendiente as? Pendiente.Confirmar)?.let {
        quien = duenoPendiente; pendiente = null
        porAprender?.let { (dicho, c) -> apuntaPersona(dicho, c) }
        porAprender = null
        sigue(it.accion)
    } }
    fun descarta() { pendiente = null; porAprender = null; cancelada = true; di(s(R.string.h_cancelado), Tono.BIEN); sigue() }

    fun elige(c: Contacto) {
        val p = pendiente as? Pendiente.Elegir ?: return
        quien = duenoPendiente
        pendiente = null
        di(c.nombre, Tono.USUARIO)
        val yaConfirmada = !p.antesDeConfirmar && c in p.opciones
        p.dicho?.let { if (yaConfirmada) apuntaPersona(it, c) else porAprender = it to c }
        val elegida = Accion(p.accion.nombre, p.accion.datos + ((if (p.accion.nombre == "make_call") "contact" else "to") to c.telefono))
        if (yaConfirmada) return sigue(elegida)
        // todavía no se ha confirmado, o es alguien que no estaba entre lo confirmado: vuelve a la cola y pasa por Guardia con su nombre
        val conNombre = Accion(elegida.nombre, elegida.datos + (A_NOMBRE to c.nombre))
        cola.addFirst(conNombre); confiadas += conNombre
        sigue()
    }

    /**
     * La persona de un mensaje o una llamada, antes de confirmar nada. Con varias en la agenda, se pregunta cuál. Con una sola que solo se
     * parece («Juan» → «Juan Pérez», un apodo), la acción va ya con su número y su nombre, para que la confirmación enseñe a quién va de
     * verdad. Nada si ya es un número, una persona aprendida («mamá»), ya se eligió o lo pide una voz desconocida (no ve la agenda).
     */
    private fun persona(a: Accion): Pair<Accion, Pendiente.Elegir?> {
        val k = when (a.nombre) { "send_message" -> "to"; "make_call" -> "contact"; else -> return a to null }
        val dicho = a[k]?.takeIf { it.isNotBlank() } ?: return a to null
        if (desconocido || a[A_NOMBRE] != null || dicho.count(Char::isDigit) >= 3 || memoria.palabra(Clase.PERSONA, dicho) != null) return a to null
        val l = entorno.buscaContactos(dicho)
        return when {
            l.size >= 2 -> a to Pendiente.Elegir(a, l.take(OFRECIDOS), dicho, s(R.string.cual), antesDeConfirmar = true)
            l.size == 1 && Comprobador.llano(l[0].nombre) != Comprobador.llano(dicho).removePrefix("a ") -> Accion(a.nombre, a.datos + (k to l[0].telefono) + (A_NOMBRE to l[0].nombre)) to null
            else -> a to null
        }
    }

    /**
     * «Ana» entre «Ana López» y «Mariana»: el nombre entero igual, o si no, el único que tiene todas las palabras dichas. Entiende
     * «el contacto es Jime» o «me refiero a Jime»; y si la persona no estaba entre las opciones pero en la agenda solo hay una, es esa.
     */
    private fun eligeDicho(opciones: List<Contacto>, dicho0: String): Contacto? {
        val dicho = PRESENTA.replace(dicho0, "").trim()
        opciones.filter { Comprobador.llano(it.nombre) == dicho }.singleOrNull()?.let { return it }
        val w = dicho.split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty()) return null
        opciones.filter { o -> Comprobador.llano(o.nombre).split(' ').let { n -> w.all { it in n } } }.singleOrNull()?.let { return it }
        if (dicho == dicho0) return null
        val otras = entorno.buscaContactos(dicho)
        return otras.filter { Comprobador.llano(it.nombre) == dicho }.singleOrNull() ?: otras.singleOrNull()
    }

    /** ¿Contesta a lo que se preguntó o es una orden nueva? */
    private fun esRespuesta(p: Pendiente.Dato, t: String): Boolean = when (p.dato) {
        "text", "body", "title" -> true
        "duration" -> Tiempos.duracion(t) != null
        "time", "when" -> Tiempos.momento(t, entorno.hoy()) != null && t.split(' ').size <= 8
        else -> t.split(' ').size <= 4
    }

    private fun pregunta(accion: String, dato: String) = s(
        when (dato) {
            "to", "contact", "name" -> R.string.p_quien
            "text" -> if (accion == "send_message" || accion == "reply") R.string.p_mensaje else R.string.p_texto
            "time", "when" -> R.string.p_cuando
            "duration" -> R.string.p_duracion
            "title" -> R.string.p_titulo
            "item" -> R.string.p_cosa
            "list" -> R.string.p_lista
            "place" -> R.string.p_donde
            "app" -> R.string.p_app
            else -> R.string.p_otro
        },
    )

    /** En lo delicado se enseña a quién va de verdad: «mamá (Lucía Prieto)». */
    private fun aQuien(dicho: String) = memoria.palabra(Clase.PERSONA, dicho)?.substringBefore('\u001F')?.let { "$dicho ($it)" } ?: dicho
}
