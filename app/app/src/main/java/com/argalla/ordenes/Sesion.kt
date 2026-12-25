package com.argalla.ordenes

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.argalla.ordenes.auditoria.Registro
import com.argalla.ordenes.ejecutar.A_ROTULO
import com.argalla.ordenes.ejecutar.Agente
import com.argalla.ordenes.ejecutar.Buscador
import com.argalla.ordenes.ejecutar.Contacto
import com.argalla.ordenes.ejecutar.Ejecutor
import com.argalla.ordenes.ejecutar.Resultado
import com.argalla.ordenes.ejecutar.agenteAndroid
import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.memoria.Recuerdo
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Contexto
import com.argalla.ordenes.pantalla.Fase
import com.argalla.ordenes.pantalla.ServicioAvisos
import com.argalla.ordenes.voz.FicheroWav
import com.argalla.ordenes.voz.FuenteAudio
import com.argalla.ordenes.voz.Microfono
import com.argalla.ordenes.voz.Voz
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Todo lo que la burbuja necesita para pintarse, de una vez: así no lee la sesión campo a campo. */
data class Cara(val fase: Fase, val texto: String, val detalle: String, val pendiente: Pendiente?, val ocupado: Boolean, val enBurbuja: Boolean, val estado: Estado, val agente: Boolean)

enum class Estado { CARGANDO, SIN_MODELO, LISTO, ERROR }

/** Un alta de voz en marcha: tres frases leídas en voz alta. */
data class Alta(val id: String, val nombre: String, val frases: List<String>, val grabadas: List<ShortArray> = emptyList(), val grabando: Boolean = false, val aviso: String = "", val terminada: Boolean = false)


/**
 * La conversación con el teléfono tal como la usan las pantallas: la [Conversacion] (sin Android) más lo que es de Android
 * alrededor de ella. La voz (escuchar, contestar en voz alta, saber quién habla), cargar los modelos, las pantallas de «Lo que he
 * aprendido» y «Voces», y el [Entorno] real: el modelo pequeño, el Ejecutor, la búsqueda en pantalla y el agente.
 * Vive con la app, no con una pantalla: la usan la pantalla principal y la burbuja.
 */
/** Acciones que solo dejan un formulario relleno para que alguien lo guarde. */
private val FORMULARIOS = setOf("add_contact", "create_event")

/** Cuántas veces seguidas se escucha sin que nadie toque nada: con la tele puesta, la charla se acaba sola. */
private const val SEGUIDAS_MAX = 3

/** Lo que se espera a que alguien empiece a hablar cuando se escucha sin que lo haya pedido. */
private const val SIGO_MS = 6_000L

class Sesion(private val app: App) {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val motor = app.motor
    private val registro = app.registro
    private val escucha = app.escucha
    private val habla = app.habla
    private val huellas = app.huellas
    private val depurable get() = app.depurable

    private fun s(id: Int, vararg a: Any) = app.textos.getString(id, *a)
    private fun idioma(): java.util.Locale = app.textos.resources.configuration.locales[0]

    // ---------- quién habla ----------
    /** El perfil de quien da la orden: el dueño al escribir, la voz reconocida al hablar, o «nadie» si no se reconoce. */
    private var perfil = Memoria.DUENO
    /** La orden la dice una voz que no está dada de alta: sin memoria de nadie y solo lo inofensivo. */
    private var desconocido = false
    var hablante by mutableStateOf(""); private set

    // ---------- la conversación ----------
    private val ejecutor: Ejecutor = Ejecutor(app, app.almacen, { conversacion.memoria }) { agente.porQueNo() }
    private val agente: Agente = agenteAndroid(app, ejecutor) { conversacion.memoria }
    private val buscador = Buscador(
        app.pantalla, { id, a -> app.textos.getString(id, *a) }, { t, reservado -> registro.apunta("BUSCA", t, reservado) }, ::idioma, android.os.SystemClock::elapsedRealtime,
    )
    val conversacion: Conversacion = Conversacion(EntornoAndroid(), app.memorias::de, ambito, OyenteDeVoz())

    val lineas get() = conversacion.lineas
    val pendiente get() = conversacion.pendiente
    /** Mientras se copia un modelo nuevo no se aceptan órdenes: el agente podría arrancar con el fichero a medias. */
    private var instalando by mutableStateOf(false)
    val ocupado get() = conversacion.ocupado || instalando
    val puedeCorregir get() = conversacion.puedeCorregir
    val rutinaPropuesta get() = conversacion.rutinaPropuesta
    val sugerencia get() = conversacion.sugerencia
    val ultimaAccion get() = conversacion.ultimaAccion

    var estado by mutableStateOf(Estado.CARGANDO); private set
    /** El agente está tocando la pantalla: su tarjeta manda y la burbuja no recibe toques. */
    var agenteEnMarcha by mutableStateOf(false); private set

    // ---------- voz ----------
    var voz by mutableStateOf(false); private set
    /** La orden se da a la burbuja, con otra app delante: la respuesta sale en la tarjeta flotante y no en la pantalla de voz. */
    var enBurbuja by mutableStateOf(false); private set
    var fase by mutableStateOf(Fase.QUIETA); private set
    var vozTexto by mutableStateOf(""); private set
    var vozDetalle by mutableStateOf(""); private set
    val oidoParcial = escucha.oido
    /** Lo que dibujan las cintas: la voz del usuario o la de la respuesta. */
    val bandas: () -> FloatArray = { if (fase == Fase.RESPONDIENDO) habla.espectro.value else escucha.espectro.value }
    /** La orden llegó hablando: se contesta en voz alta (decisión abierta 2: por ahora, solo entonces). */
    private var hablada = false
    /** Número de la primera línea de la respuesta en curso (por número, no por posición: la conversación se recorta). */
    private var desde = 0
    private var finVoz = 0L
    /** Se escucha sin que nadie lo haya pedido, tras contestar: la respuesta sigue a la vista y el silencio no es un error. */
    var siguiendo by mutableStateOf(false); private set
    private var seguidas = 0
    /** Nuestra pantalla está a la vista. Fuera de ella solo escucha la burbuja, que se ve: nunca un micrófono abierto sin que se note. */
    private var aLaVista = false
    fun seVe(si: Boolean) {
        aLaVista = si
        if (!si && voz && !enBurbuja && !ocupado && fase == Fase.ESCUCHANDO) cierraVoz()
    }
    private fun suenaAlgo() = (app.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager).isMusicActive
    /** Seguir escuchando tras contestar; se puede apagar en «La burbuja». */
    private val seguirHablando get() = app.getSharedPreferences("app", android.content.Context.MODE_PRIVATE).getBoolean("seguir", true)
    private var fuentePrueba: (() -> FuenteAudio)? = null

    /** Lo que pinta la burbuja. Se lee como estado de Compose: quien lo mire con `snapshotFlow` se entera de cada cambio. */
    val cara: Cara get() = Cara(fase, vozTexto, vozDetalle, pendiente, ocupado, enBurbuja, estado, agenteEnMarcha)

    // ---------- pantallas ----------
    var aprendido by mutableStateOf<List<Recuerdo>?>(null); private set
    var voces by mutableStateOf<List<Voz>?>(null); private set
    var alta by mutableStateOf<Alta?>(null); private set
    var verRegistro by mutableStateOf(false); private set

    init { carga() }

    /** El [Entorno] de verdad: el modelo pequeño, el Ejecutor, la búsqueda en pantalla, el agente y los avisos. */
    private inner class EntornoAndroid : Entorno {
        override suspend fun entiende(orden: String) = motor.entiende(orden)

        override suspend fun hace(e: Encargo): Resultado {
            val a = e.accion
            return when (a.nombre) {
                "find_on_screen" -> { if (voz) fase = Fase.ACTUANDO; buscador.busca(e.orden, a["more"] != null) { vozDetalle = it } }
                "open_found" -> buscador.abre(Contexto.cual(e.orden), a[A_ROTULO])
                else -> {
                    val r = ejecutor.ejecuta(a, e.orden)
                    // el modelo pequeño deja el formulario relleno (contacto, evento) y ahí se paraba: si hay agente, lo revisa y lo
                    // guarda como lo haría el dueño. Guardar no es delicado; la Guardia mira cada paso igual
                    if (r is Resultado.Hecho && a.nombre in FORMULARIOS && agente.disponible()) {
                        if (voz) fase = Fase.ACTUANDO
                        agenteEnMarcha = true
                        voy()
                        return try {
                            agente.hace(e.orden, e.hechas + "the ${if (a.nombre == "add_contact") "new contact" else "new event"} form is already open and filled in from the request: check it against the request, fix what is wrong, tap Save, and then say done", aqui = true, callado = e.enBurbuja, reservado = e.reservado, hilo = e.hilo)
                        } catch (c: CancellationException) { throw c } catch (x: Exception) { r } finally { agenteEnMarcha = false }
                    }
                    if (r !is Resultado.EnPantalla) return r
                    if (voz) fase = Fase.ACTUANDO
                    agenteEnMarcha = true
                    voy()
                    // «desde aquí» solo si de verdad sigue habiendo otra app delante (la orden pudo confirmarse luego en la nuestra)
                    val desdeAqui = e.aqui && app.pantalla()?.delante()?.let { !it.inicio && !it.nuestra } == true
                    try { agente.hace(e.orden, e.hechas, aqui = desdeAqui, callado = e.enBurbuja, reservado = e.reservado, hilo = e.hilo) }
                    catch (c: CancellationException) { throw c }
                    catch (x: Exception) { Resultado.Error(s(R.string.modelo_error, x.message.orEmpty())) }
                    finally { agenteEnMarcha = false }
                }
            }
        }

        /** El agente tarda: antes de ponerse, se dice algo (solo si la orden llegó hablando). La respuesta lo corta si llega antes. */
        private fun voy() { if (voz && hablada) habla.di(s(R.string.v_voy), idioma()) {} }

        override fun buscaContactos(texto: String) = ejecutor.buscaContactos(texto)

        override fun reflejo() = if (agente.disponible()) app.reflejo else null

        /** El modelo grande completa la frase con lo hablado antes. Se queda cargado un rato por si después hace falta el agente. */
        override suspend fun reformula(hilo: String, dicho: String): String? {
            if (!agente.disponible()) return null
            val m = app.motorAgente
            return try {
                m.prepara()
                com.argalla.ordenes.nucleo.Reformula.lee(m.piensa(com.argalla.ordenes.nucleo.Reformula.sistema, com.argalla.ordenes.nucleo.Reformula.turno(hilo, dicho), com.argalla.ordenes.nucleo.Reformula.FORMATO, aparte = true))
            } catch (c: CancellationException) { throw c } catch (_: Exception) { null } finally { m.descansa() }
        }
        override fun delante() = app.pantalla()?.delante()
        override fun queTocaria(objetivo: String) = app.pantalla()?.queTocaria(objetivo)
        override fun esTelefonoDelante() = app.pantalla()?.delante()?.telefono == true
        override fun paraResponder(): Respondible? {
            val sv = ServicioAvisos.activo ?: return null
            val u = sv.ultimoConRespuesta() ?: return Respondible(false)
            return Respondible(true, u.sbn.key, u.quien, com.argalla.ordenes.nucleo.Guardia.esReservada(u.app, u.sbn.packageName))
        }
        override fun hayBusquedaEn(app: String) = buscador.hayBusquedaEn(app)
        override fun hayHallazgosEn(app: String) = buscador.hayHallazgosEn(app)
        override fun textoHallado(cual: Int) = buscador.textoDe(cual)
        override fun texto(id: Int, vararg a: Any) = s(id, *a)
        override fun apunta(tipo: String, texto: String, reservado: Boolean) {
            if (depurable) android.util.Log.d("Ordenes", "[$tipo] " + if (reservado) Registro.RESERVADO else texto)
            registro.apunta(tipo, texto, reservado)
        }
        override fun ahora() = android.os.SystemClock.elapsedRealtime()
        override fun hoy(): java.time.LocalDateTime = java.time.LocalDateTime.now()
    }

    /** Lo que la conversación le cuenta a la voz: cuánto se tardó en contestar, y que ya puede decirlo en voz alta. */
    private inner class OyenteDeVoz : Oyente {
        override fun dijo(tono: Tono) {
            if (finVoz > 0 && tono != Tono.USUARIO) {
                val ms = android.os.SystemClock.elapsedRealtime() - finVoz
                registro.apunta("TIEMPO", "de terminar de hablar a la respuesta: $ms ms")
                finVoz = 0
            }
        }
        override fun acabo() = contesta()
    }

    private fun dueno() = huellas.lista().firstOrNull { it.id == Memoria.DUENO } ?: Voz(Memoria.DUENO, "", FloatArray(0), 0)

    /** Quien escribe tiene el teléfono desbloqueado en la mano: cuenta como el dueño. */
    private fun ponHablante(v: Voz?) {
        perfil = v?.id ?: NADIE_PERFIL
        desconocido = v == null
        hablante = v?.nombre.orEmpty()
    }

    private fun quien() = Quien(perfil, !desconocido)
    private val elDueno get() = Quien(Memoria.DUENO, true)

    // ---------- órdenes ----------

    fun recibe(t: String, alAgente: Boolean = false, hablada: Boolean = false) {
        if (t.isBlank() || ocupado) return
        // una orden escrita no se contesta en voz alta, aunque la anterior fuera hablada
        this.hablada = hablada
        if (!hablada) ponHablante(dueno())
        conversacion.recibe(t, quien(), enBurbuja, alAgente)
    }

    fun confirma() = conversacion.confirma()
    fun descarta() = conversacion.descarta()
    fun elige(c: Contacto) = conversacion.elige(c)
    fun noEraEsto() = conversacion.noEraEsto()
    fun describe(a: Accion) = conversacion.describe(a)
    fun guardaRutina(nombre: String) = conversacion.guardaRutina(nombre)
    fun rechazaRutina() = conversacion.rechazaRutina()
    fun rechazaSugerencia() = conversacion.rechazaSugerencia()
    fun aceptaSugerencia() { hablada = false; enBurbuja = false; conversacion.aceptaSugerencia(elDueno) }

    /** Al abrir: lo que se suele hacer a esta hora y hoy no se ha hecho. Solo se propone. */
    fun miraSugerencia() { if (estado == Estado.LISTO) conversacion.miraSugerencia(elDueno) }

    /** Corta lo que se esté haciendo y olvida lo que quedaba por preguntar: se esconde la burbuja o se apaga la pantalla. */
    fun abandona() {
        conversacion.abandona()
        agenteEnMarcha = false
        cierraVoz()
    }

    /** Se acaba la conversación sobre lo que hay en pantalla (se esconde la burbuja o se bloquea el teléfono). */
    fun olvidaPantalla() { buscador.olvida() }

    // ---------- voz ----------

    /** Abre la pantalla de voz y empieza a escuchar. [prueba] sustituye al micrófono (solo en la versión de pruebas). */
    fun abreVoz(prueba: (() -> FuenteAudio)? = null, burbuja: Boolean = false) {
        if (estado != Estado.LISTO || ocupado) return
        fuentePrueba = prueba
        enBurbuja = burbuja
        voz = true
        habla.calla()
        seguidas = 0
        precargaAgente()
        escuchaOtraVez()
    }

    /**
     * Se carga el modelo grande mientras se habla (plan de conversación, E1): tarda 12–16 s y antes se cargaba al hacer falta. Se suelta
     * solo a los 3 minutos si nadie lo usa.
     */
    private fun precargaAgente() {
        if (!agente.disponible()) return
        ambito.launch(Dispatchers.IO) {
            try { app.motorAgente.prepara() } catch (c: CancellationException) { throw c } catch (_: Exception) { } finally { app.motorAgente.descansa() }
        }
    }

    fun escuchaOtraVez() = escuchar(false)

    /** [sigue]: tras contestar, por si se quiere decir algo más (plan de conversación, E4): unos segundos, y si nadie habla se calla. */
    private fun escuchar(sigue: Boolean) {
        if (ocupado) return
        siguiendo = sigue
        fase = Fase.ESCUCHANDO
        if (!sigue) vozTexto = ""
        vozDetalle = s(if (sigue) R.string.v_te_escucho else R.string.v_di_algo)
        // un audio de pruebas solo se usa una vez: al seguir, repetiría la misma orden sin fin
        val fuente = (if (sigue) null else fuentePrueba) ?: { Microfono() }
        escucha.empieza(idioma(), fuente, if (sigue || pendiente != null) SIGO_MS else 0) { texto, error, fin ->
            if (!voz) return@empieza
            siguiendo = false
            // al seguir, lo que se oye con algo sonando en el teléfono es eso, no una orden
            val ajeno = sigue && suenaAlgo()
            // nadie ha dicho nada, o al seguir se oyó algo que no era una frase: no es un error, se deja lo que había a la vista
            if (ajeno || texto == null && (sigue || (pendiente != null && error == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT))) {
                registro.apunta("OIDO", if (ajeno) "suena algo en el teléfono: no se hace caso" else "silencio: se deja de escuchar")
                fase = Fase.QUIETA
                vozDetalle = ""
                return@empieza
            }
            if (sigue && com.argalla.ordenes.nucleo.Seguimiento.despide(texto.orEmpty())) { registro.apunta("OIDO", "se despide"); return@empieza cierraVoz() }
            if (texto == null) {
                registro.apunta("OIDO", "no se entendió (código del reconocedor $error)")
                fase = Fase.QUIETA
                vozTexto = ""
                vozDetalle = s(if (error == android.speech.SpeechRecognizer.ERROR_CLIENT) R.string.v_sin_reconocedor else R.string.v_no_oi)
                return@empieza
            }
            val respuesta = vozTexto
            vozTexto = texto.replaceFirstChar(Char::uppercaseChar)
            vozDetalle = ""
            fase = Fase.PENSANDO
            finVoz = fin
            // sin voces dadas de alta, quien habla es el dueño (no la última voz desconocida)
            if (!huellas.hayAlguna) { desde = conversacion.siguienteLinea; ponHablante(dueno()); return@empieza recibe(texto, hablada = true) }
            val audio = escucha.ultimoAudio()
            ambito.launch {
                val t = android.os.SystemClock.elapsedRealtime()
                val (quien, parecido) = withContext(Dispatchers.Default) { runCatching { huellas.quien(audio) }.getOrDefault(null to 0f) }
                val linea = "huella ${android.os.SystemClock.elapsedRealtime() - t} ms → ${quien?.nombre ?: "desconocida"} (parecido ${"%.2f".format(parecido)})"
                if (depurable) android.util.Log.d("Ordenes", linea)
                registro.apunta("VOZ", linea)
                if (!voz) return@launch
                // nadie le había pedido que escuchara: si no es una voz de la casa (la tele, alguien al lado), no se le hace caso
                if (sigue && quien == null) { finVoz = 0; vozTexto = respuesta; vozDetalle = ""; fase = Fase.QUIETA; return@launch }
                desde = conversacion.siguienteLinea
                ponHablante(quien)
                vozDetalle = quien?.nombre ?: s(R.string.voz_desconocida)
                recibe(texto, hablada = true)
            }
        }
    }

    /** Solo en la versión de pruebas: como si se le hubiera dicho [texto] a la burbuja. */
    fun dichoEnBurbuja(texto: String) {
        if (estado != Estado.LISTO || ocupado) return
        escucha.para(); habla.calla()
        precargaAgente()
        enBurbuja = true; voz = true
        vozTexto = texto.replaceFirstChar(Char::uppercaseChar); vozDetalle = ""
        fase = Fase.PENSANDO
        desde = conversacion.siguienteLinea
        finVoz = android.os.SystemClock.elapsedRealtime()
        ponHablante(dueno())
        recibe(texto, hablada = true)
    }

    fun cierraVoz() {
        enBurbuja = false
        siguiendo = false
        voz = false
        hablada = false
        escucha.para()
        habla.calla()
        fase = Fase.QUIETA
    }

    /** Al acabar de atender una orden hablada: la respuesta se dice en voz alta y, si queda una pregunta, se vuelve a escuchar. */
    private fun contesta() {
        if (!voz || !hablada) return
        val p = pendiente
        val dicho = (lineas.filter { it.id >= desde && it.tono != Tono.USUARIO }.map { it.texto } + listOfNotNull(p?.pregunta)).joinToString(" ")
        vozDetalle = vozTexto
        vozTexto = dicho
        fase = Fase.RESPONDIENDO
        registro.apunta("HABLA", dicho, conversacion.reservado)
        habla.di(dicho, idioma()) {
            if (!voz) return@di
            // con el teléfono bloqueado o la pantalla apagada no se escucha a nadie: un «sí» lo podría decir cualquiera. Y con nuestra
            // pantalla tapada, tampoco: no se vería que el micrófono está abierto
            val bloqueado = (app.getSystemService(android.content.Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked ||
                !(app.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
            val puede = !bloqueado && (enBurbuja || aLaVista)
            if (puede && (p is Pendiente.Dato || p is Pendiente.Confirmar || p is Pendiente.Quien || conversacion.esperaCorreccion)) { desde = conversacion.siguienteLinea; escuchaOtraVez(); return@di }
            fase = Fase.QUIETA
            if (!puede || !seguirHablando || !conversacion.puedeSeguir || seguidas >= SEGUIDAS_MAX) return@di
            val mia = conversacion.siguienteLinea
            ambito.launch {
                // la cola de la propia voz también cuenta como «sonando»: se le da un momento
                kotlinx.coroutines.delay(300)
                if (suenaAlgo()) kotlinx.coroutines.delay(500)
                if (suenaAlgo() || !voz || ocupado || fase != Fase.QUIETA || conversacion.siguienteLinea != mia || !(enBurbuja || aLaVista)) return@launch
                seguidas++
                escuchar(sigue = true)
            }
        }
    }

    // ---------- modelos ----------

    fun carga() = ambito.launch {
        estado = Estado.CARGANDO
        estado = try { if (motor.prepara()) Estado.LISTO else Estado.SIN_MODELO } catch (e: Exception) { conversacion.di(s(R.string.modelo_error, e.message.orEmpty()), Tono.MAL); Estado.ERROR }
        miraSugerencia()
    }

    fun instala(uri: Uri) = ambito.launch {
        estado = Estado.CARGANDO
        try {
            withContext(Dispatchers.IO) { app.contentResolver.openInputStream(uri)!!.use(motor::instala) }
            carga()
        } catch (e: Exception) { conversacion.di(s(R.string.modelo_error, e.message.orEmpty()), Tono.MAL); estado = Estado.SIN_MODELO }
    }

    fun instalaAgente(uri: Uri) = ambito.launch {
        instalando = true
        try {
            withContext(Dispatchers.IO) { app.contentResolver.openInputStream(uri)!!.use(app.motorAgente::instala) }
            conversacion.di(s(R.string.agente_listo), Tono.BIEN)
        } catch (e: Exception) { conversacion.di(s(R.string.modelo_error, e.message.orEmpty()), Tono.MAL) } finally { instalando = false }
    }

    // ---------- registro, lo aprendido y voces ----------

    fun abreRegistro() { verRegistro = true }
    fun cierraRegistro() { verRegistro = false }
    val elRegistro get() = registro

    /** «Lo que he aprendido» es del dueño: abrirlo no cambia quién habla. */
    private val memoriaDueno get() = app.memorias.de(Memoria.DUENO)
    fun abreAprendido() { aprendido = memoriaDueno.lista() }
    fun cierraAprendido() { aprendido = null }
    fun olvida(id: Long) { memoriaDueno.olvida(id); aprendido = memoriaDueno.lista() }
    fun olvidaTodo() { memoriaDueno.olvidaTodo(); aprendido = memoriaDueno.lista() }
    /** El paquete de mejora del dueño: sus fallos apuntados, ya sin nombres ni números. Solo sale si él lo comparte. */
    fun paqueteDeMejora(): String =
        com.argalla.ordenes.nucleo.Paquete.texto(memoriaDueno.fallos().takeLast(100), app.reflejo.palabrasDeOrden(), BuildConfig.VERSION_NAME)

    fun abreVoces() { voces = huellas.lista() }
    fun cierraVoces() { voces = null; alta = null; escucha.para() }
    fun olvidaVoz(id: String) { huellas.borra(id); voces = huellas.lista() }

    fun empiezaAlta(nombre: String, dueno: Boolean) {
        val frases = app.textos.resources.getStringArray(R.array.frases_alta).toList()
        alta = Alta(if (dueno) Memoria.DUENO else "p" + System.currentTimeMillis(), nombre.ifBlank { s(R.string.yo) }, frases)
        sigueAlta()
    }

    /** Graba la frase que toca; tras la última, da de alta la voz. [prueba] sustituye al micrófono (versión de pruebas). */
    fun sigueAlta(prueba: ((Int) -> FuenteAudio)? = null) {
        val a = alta ?: return
        val i = a.grabadas.size
        alta = a.copy(grabando = true, aviso = s(R.string.alta_lee, i + 1, a.frases.size))
        escucha.graba(prueba?.let { p -> { p(i) } } ?: { Microfono() }) { pcm ->
            val b = alta ?: return@graba
            if (pcm == null || pcm.size < 16_000) { alta = b.copy(grabando = false, aviso = s(R.string.alta_otra_vez)); return@graba }
            val g = b.grabadas + listOf(pcm)
            if (g.size < b.frases.size) { alta = b.copy(grabadas = g, grabando = false, aviso = s(R.string.alta_bien)); return@graba sigueAlta(prueba) }
            alta = b.copy(grabadas = g, grabando = false, aviso = s(R.string.alta_calculando))
            ambito.launch {
                val ok = withContext(Dispatchers.Default) { runCatching { huellas.alta(b.id, b.nombre, g) }.getOrDefault(false) }
                alta = b.copy(grabadas = g, terminada = ok, aviso = s(if (ok) R.string.alta_lista else R.string.alta_fallo, b.nombre))
                voces = huellas.lista()
            }
        }
    }

    fun empiezaAltaPrueba(nombre: String, dueno: Boolean, wavs: List<java.io.File>) {
        val frases = app.textos.resources.getStringArray(R.array.frases_alta).toList()
        alta = Alta(if (dueno) Memoria.DUENO else "p" + System.currentTimeMillis(), nombre.ifBlank { s(R.string.yo) }, frases)
        sigueAlta { k -> FicheroWav(wavs[k % wavs.size]) }
    }

    fun cierraAlta() { escucha.para(); alta = null; voces = huellas.lista() }
}
