package com.argalla.ordenes.motor

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/** El modelo grande (Gemma 4) que maneja las apps. Se carga solo cuando hace falta y se suelta al rato: ocupa varios GB. */
class MotorAgente(private val ctx: Context, private val ambito: CoroutineScope) : com.argalla.ordenes.ejecutar.Cerebro {
    private val cerrojo = Mutex()
    private var engine: Engine? = null
    /** El encargo de soltar el modelo. Se arma y se desarma desde varios hilos: siempre dentro de [arma] y [desarma]. */
    private var suelta: Job? = null
    private var encargo = 0
    /** La conversación con las instrucciones ya leídas: cada paso trabaja sobre una copia suya y solo lee lo nuevo. */
    private var base: Pair<String, Conversation>? = null
    /** La copia falló una vez en este teléfono: se vuelve a lo de antes (una conversación nueva por paso). */
    private var sinCopia = false
    /** La conversación del paso siguiente, con las instrucciones ya leídas (ver [adelanto]). Se usa una sola vez. */
    private var lista: Pair<String, Conversation>? = null

    private val dentro get() = File(ctx.filesDir, "agente.litertlm")

    /** Para probar sin copiarlo a mano, igual que el pequeño. */
    private val fichero get() = ctx.getExternalFilesDir(null)?.let { File(it, "agente.litertlm") }?.takeIf { it.exists() && (ctx.applicationContext as com.argalla.ordenes.App).fueraVale } ?: dentro
    override val hay get() = fichero.exists()

    fun instala(origen: InputStream) {
        val tmp = File(ctx.filesDir, "agente.tmp")
        tmp.outputStream().use { origen.copyTo(it, 1 shl 20) }
        check(tmp.renameTo(dentro)) { "No se pudo guardar el modelo" }
    }

    /**
     * El acelerador de escritura (decodificación especulativa, MTP) que trae el fichero oficial. Medido en el S25 el 18-12 con el
     * formato obligado de respuesta: escribir pasa de 1,2–1,5 s a 0,6–0,75 s y cada paso de ~4,5 a ~3,7 s, con las mismas
     * respuestas. Encendido por defecto; se puede apagar desde las pruebas (`--es mtp no`).
     */
    var acelerado: Boolean
        get() = ctx.getSharedPreferences("app", Context.MODE_PRIVATE).getBoolean("mtp", true)
        set(v) { ctx.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putBoolean("mtp", v).apply() }

    /**
     * Leer las instrucciones del paso siguiente mientras la pantalla se asienta, con el acelerador puesto (sin él ya están leídas en
     * [base]). Debería ahorrar 1–2 s por paso, pero no se ha medido en un teléfono: apagado hasta entonces (`--es adelanto si`).
     */
    var adelanto: Boolean
        get() = ctx.getSharedPreferences("app", Context.MODE_PRIVATE).getBoolean("adelanto", false)
        set(v) { ctx.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putBoolean("adelanto", v).apply() }

    private fun desarma() = synchronized(this) { encargo++; suelta?.cancel(); suelta = null }

    /** Suelta el modelo ya: el siguiente uso lo carga otra vez, con los ajustes que haya ahora. */
    suspend fun reinicia() = withContext(Dispatchers.IO) { desarma(); cerrojo.withLock { sueltaBase(); sinCopia = false; engine?.close(); engine = null } }

    private fun sueltaBase() { base?.second?.let { runCatching { it.close() } }; base = null; sueltaLista() }
    private fun sueltaLista() { lista?.second?.let { runCatching { it.close() } }; lista = null }

    /** Un controlador gráfico malo no lanza una excepción: tira la app. La marca que queda en disco evita repetirlo. */
    @OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
    private fun carga(): Engine {
        (ctx.applicationContext as com.argalla.ordenes.App).registro.apunta("AGENTE", "carga del modelo, acelerador de escritura: ${if (acelerado) "sí" else "no"}")
        val marca = File(ctx.filesDir, "gpu_probando")
        val hayGpu = listOf("/vendor/lib64/libOpenCL.so", "/system/vendor/lib64/libOpenCL.so", "/system/lib64/libOpenCL.so").any { File(it).exists() }
        val mtp = com.google.ai.edge.litertlm.SpeculativeDecodingConfig(if (acelerado) com.google.ai.edge.litertlm.SpeculativeDecodingMode.ON else com.google.ai.edge.litertlm.SpeculativeDecodingMode.OFF)
        fun crea(b: Backend) = Engine(EngineConfig(modelPath = fichero.path, backend = b, maxNumTokens = 4096, cacheDir = ctx.cacheDir.path, speculativeDecodingConfig = mtp)).also { it.initialize() }
        if (hayGpu && !marca.exists()) {
            marca.createNewFile()
            try { return crea(Backend.GPU()).also { marca.delete() } } catch (_: Exception) { }
        }
        return crea(Backend.CPU())
    }

    override suspend fun prepara(): Unit = withContext(Dispatchers.IO) {
        desarma()
        cerrojo.withLock { if (engine == null) engine = carga() }
    }

    private fun config(sistema: String, precarga: Boolean) = ConversationConfig(
        systemInstruction = Contents.of(sistema), samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 1.0, seed = 1),
        enableResponseFormat = true, prefillPrefaceOnInit = precarga,
    )

    /**
     * Una respuesta suelta, sin memoria: todo lo que necesita saber va en [turno]. Se puede cancelar a medias.
     *
     * Las instrucciones son las mismas en todos los pasos de una tarea: se leen una vez (`prefillPrefaceOnInit`, LiteRT-LM 0.21) en
     * una conversación base y cada paso es una copia suya (`clone`). En el emulador (18-12) leer baja de ~20 s a ~5–8 s por paso.
     * Pero copia y acelerador de escritura juntos fallan al cabo de unos pasos («Failed to invoke the compiled model»): con el
     * acelerador encendido se usa una conversación nueva por paso, como antes. Si una copia falla, el paso se repite sin copia.
     */
    override suspend fun piensa(sistema: String, turno: String, formato: String, aparte: Boolean): String = withContext(Dispatchers.Default) {
        // si alguien (la precarga, el reformulador) dejó armado el soltarlo, se desarma: se está usando, y quien lo usa lo suelta al acabar
        desarma()
        cerrojo.withLock {
            // si se soltó mientras esperaba una respuesta del dueño, se vuelve a cargar en vez de fallar a media tarea
            val e = engine ?: carga().also { engine = it }
            val t = System.nanoTime()
            if (!aparte && !sinCopia && !acelerado) {
                try {
                    val nueva = base?.first != sistema
                    if (nueva) { sueltaBase(); base = sistema to e.createConversation(config(sistema, precarga = true)) }
                    val tb = System.nanoTime()
                    base!!.second.clone().use { c ->
                        tiempo("tiempos: ${if (nueva) "leer instrucciones ${(tb - t) / 1_000_000} ms, " else ""}copiar ${(System.nanoTime() - tb) / 1_000_000} ms")
                        return@withLock responde(c, turno, formato)
                    }
                } catch (x: Exception) {
                    if (x is CancellationException) throw x
                    sinCopia = true; sueltaBase()
                    tiempo("la copia de la conversación falló (${x.message?.lineSequence()?.lastOrNull { it.isNotBlank() }}): se repite el paso con una conversación nueva, y así en adelante")
                }
            }
            if (!aparte) lista?.let { (s, c) ->
                lista = null
                if (s != sistema) runCatching { c.close() }
                else try {
                    tiempo("tiempos: instrucciones ya leídas")
                    return@withLock c.use { responde(it, turno, formato) }.also { adelanta(sistema) }
                } catch (x: Exception) {
                    if (x is CancellationException) throw x
                    adelanto = false
                    tiempo("la conversación adelantada falló (${x.message?.lineSequence()?.lastOrNull { it.isNotBlank() }}): se repite el paso y no se adelanta más")
                }
            }
            e.createConversation(config(sistema, precarga = false)).use { c ->
                tiempo("tiempos: crear conversación ${(System.nanoTime() - t) / 1_000_000} ms")
                responde(c, turno, formato)
            }.also { if (!aparte) adelanta(sistema) }
        }
    }

    /** Prepara el paso siguiente mientras se da este. Si el paso llega antes, espera a que acabe (tenía que leerlo igual). */
    private fun adelanta(sistema: String) {
        if (!adelanto || !acelerado) return
        ambito.launch(Dispatchers.IO) {
            cerrojo.withLock {
                val e = engine ?: return@withLock
                if (lista != null) return@withLock
                try { lista = sistema to e.createConversation(config(sistema, precarga = true)) }
                catch (x: Exception) { if (x is CancellationException) throw x; adelanto = false; tiempo("no se pudo adelantar la lectura: no se intenta más") }
            }
        }
    }

    private fun tiempo(linea: String) {
        if (depurable) android.util.Log.d("Agente", linea)
        (ctx.applicationContext as com.argalla.ordenes.App).registro.apunta("AGENTE", linea)
    }

    private suspend fun responde(c: Conversation, turno: String, formato: String): String {
        val b = StringBuilder()
        val t0 = System.nanoTime()
        var primero = 0L
        var trozos = 0
        try {
            c.sendMessageAsync(turno, maxOutputToken = 320, responseFormat = ResponseFormat.regex(formato))
                .collect { m -> if (primero == 0L) primero = System.nanoTime(); trozos++; m.contents.contents.filterIsInstance<Content.Text>().forEach { b.append(it.text) } }
        } catch (e: CancellationException) { c.cancelProcess(); throw e }
        val linea = "tiempos: leer ${(primero - t0) / 1_000_000} ms, escribir ${(System.nanoTime() - primero) / 1_000_000} ms, $trozos trozos, ${b.length} letras, entrada ${turno.length} letras"
        if (depurable) android.util.Log.d("Agente", linea)
        (ctx.applicationContext as com.argalla.ordenes.App).registro.apunta("AGENTE", linea)
        return b.toString()
    }

    private val depurable get() = (ctx.applicationContext as com.argalla.ordenes.App).depurable

    /** Se queda cargado un rato por si llega otra orden. */
    override fun descansa() {
        synchronized(this) {
            suelta?.cancel()
            val mio = ++encargo
            // si mientras esperaba el cerrojo alguien ha vuelto a usar el modelo, ya no se suelta
            suelta = ambito.launch(Dispatchers.IO) { delay(180_000); cerrojo.withLock { if (synchronized(this@MotorAgente) { mio == encargo }) { sueltaBase(); engine?.close(); engine = null } } }
        }
    }
}
