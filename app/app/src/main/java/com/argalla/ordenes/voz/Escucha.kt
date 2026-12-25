package com.argalla.ordenes.voz

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** De dónde sale el audio. El micrófono de verdad, o un WAV en la versión de pruebas. */
interface FuenteAudio {
    /** Muestras por segundo, mono, 16 bits. */
    val frecuencia: Int
    fun abre(): Boolean
    /** Devuelve las muestras leídas, o -1 cuando no hay más. */
    fun lee(b: ShortArray): Int
    fun cierra()
}

class Microfono(override val frecuencia: Int = 16_000) : FuenteAudio {
    private var r: AudioRecord? = null

    @SuppressLint("MissingPermission") // se pide antes de abrir la pantalla de voz
    override fun abre(): Boolean {
        val min = AudioRecord.getMinBufferSize(frecuencia, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val a = try { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, frecuencia, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192)) } catch (_: Exception) { return false }
        if (a.state != AudioRecord.STATE_INITIALIZED) { a.release(); return false }
        a.startRecording()
        r = a
        return true
    }

    override fun lee(b: ShortArray) = r?.read(b, 0, b.size)?.takeIf { it >= 0 } ?: -1
    override fun cierra() { r?.run { try { stop() } catch (_: Exception) { }; release() }; r = null }
}

/**
 * Lee un WAV PCM de 16 bits mono. Para pruebas, al ritmo real y con 2 s de silencio al final, como quien acaba de hablar;
 * para reproducir la respuesta, de golpe y sin silencio.
 */
class FicheroWav(private val f: File, private val comoMicrofono: Boolean = true) : FuenteAudio {
    override var frecuencia = 16_000; private set
    private var raf: RandomAccessFile? = null
    private var restantes = 0L
    private var silencio = 0
    private var t0 = 0L
    private var dadas = 0L

    override fun abre(): Boolean {
        val r = RandomAccessFile(f, "r")
        // RIFF: se recorren los trozos hasta «data»; «fmt » dice el formato
        r.seek(12)
        var ok = false
        val c = ByteArray(8)
        while (r.filePointer + 8 <= r.length()) {
            r.readFully(c)
            val bb = ByteBuffer.wrap(c).order(ByteOrder.LITTLE_ENDIAN)
            val id = String(c, 0, 4, Charsets.US_ASCII)
            val largo = bb.getInt(4).toLong() and 0xFFFFFFFFL
            if (id == "fmt ") {
                val fmt = ByteArray(16); r.readFully(fmt)
                val fb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                ok = fb.getShort(0).toInt() == 1 && fb.getShort(2).toInt() == 1 && fb.getShort(14).toInt() == 16
                frecuencia = fb.getInt(4)
                r.seek(r.filePointer + largo - 16 + (largo and 1))
            } else if (id == "data") {
                restantes = minOf(largo, r.length() - r.filePointer) / 2
                break
            } else r.seek(r.filePointer + largo + (largo and 1))
        }
        if (!ok || restantes <= 0) { r.close(); return false }
        silencio = if (comoMicrofono) frecuencia * 2 else 0
        raf = r; t0 = SystemClock.elapsedRealtime(); dadas = 0
        return true
    }

    override fun lee(b: ShortArray): Int {
        val r = raf ?: return -1
        // Al ritmo del reloj, como un micrófono
        val espera = t0 + dadas * 1000 / frecuencia - SystemClock.elapsedRealtime()
        if (comoMicrofono && espera > 0) Thread.sleep(espera)
        val n: Int
        if (restantes > 0) {
            n = minOf(b.size.toLong(), restantes).toInt()
            val bytes = ByteArray(n * 2); r.readFully(bytes)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(b, 0, n)
            restantes -= n
        } else if (silencio > 0) {
            n = minOf(b.size, silencio); b.fill(0, 0, n); silencio -= n
        } else return -1
        dadas += n
        return n
    }

    override fun cierra() { raf?.close(); raf = null }
}

/**
 * Decide cuándo ha terminado de hablar: tras oír voz, [espera] ms por debajo del umbral.
 * [esperaInicio]: si en ese tiempo nadie empieza a hablar, también termina (0: espera sin límite); entonces [hablo] es false.
 * El umbral se ajusta al ruido de fondo, que es el volumen más bajo que se ha oído.
 */
class Corte(private val frecuencia: Int, private val espera: Long = 650, private val esperaInicio: Long = 0) {
    private var fondo = 1f
    private var oyo = 0L
    private var pasado = 0L
    val hablo get() = oyo >= 250
    var callado = 0L; private set

    fun mira(volumen: Float, muestras: Int): Boolean {
        val ms = muestras * 1000L / frecuencia
        fondo = minOf(fondo, volumen)
        val umbral = maxOf(.45f, fondo + .15f)
        if (volumen >= umbral) { oyo += ms; callado = 0 } else if (oyo >= 250) callado += ms
        pasado += ms
        if (esperaInicio > 0 && !hablo && pasado >= esperaInicio && volumen < umbral) return true
        return hablo && callado >= espera
    }
}

/** Lo que va oyendo la app. */
data class Oido(val parcial: String = "", val final: String? = null, val error: Int? = null, val finVoz: Long = 0)

/**
 * Escucha la voz: dibuja su espectro con audio propio y se lo pasa al reconocedor por una tubería.
 * Si el reconocedor no acepta la tubería, él usa el micrófono y el espectro se queda con el volumen.
 */
class Escucha(private val ctx: Context, private val ambito: CoroutineScope) {
    val espectro = MutableStateFlow(FloatArray(32))
    private val _oido = MutableStateFlow(Oido())
    val oido: StateFlow<Oido> = _oido

    private var rec: SpeechRecognizer? = null
    private var captura: Job? = null
    private var tubo: FileOutputStream? = null
    private var intentos = ArrayDeque<Intento>()
    private var idioma: Locale = Locale.getDefault()
    private var crear: () -> FuenteAudio = { Microfono() }
    private var esperaInicio = 0L
    /** Se acabó el tiempo sin que nadie hablara: no es un «no te he entendido». */
    @Volatile private var nadieHablo = false

    /** El audio de lo último que se dijo (hasta 12 s), para saber quién lo dijo sin volver a abrir el micrófono. */
    @Volatile private var audio = ShortArray(0)
    fun ultimoAudio(): ShortArray = audio

    /** El reconocedor dentro de la app; null o sin modelo: el del teléfono (ver [ReconocedorPropio]). */
    var propio: ReconocedorPropio? = null

    /** Se llama una vez por escucha, en el hilo principal: con el texto, o con el código de error. */
    var alTerminar: ((texto: String?, error: Int?, finVoz: Long) -> Unit)? = null

    private data class Intento(val enTelefono: Boolean, val conTubo: Boolean)

    /**
     * Empieza a escuchar; el resultado llega por [oido]. Hay que llamarlo en el hilo principal. Con [esperaInicio], si en ese tiempo
     * nadie habla termina con ERROR_SPEECH_TIMEOUT.
     */
    fun empieza(idioma: Locale, fuente: () -> FuenteAudio = { Microfono() }, esperaInicio: Long = 0, alTerminar: (texto: String?, error: Int?, finVoz: Long) -> Unit) {
        para()
        audio = ShortArray(0)
        this.alTerminar = alTerminar
        this.idioma = idioma
        this.esperaInicio = esperaInicio
        nadieHablo = false
        crear = fuente
        _oido.value = Oido()
        propio?.takeIf { it.hay }?.let { r -> return escuchaPropia(r, fuente, alTerminar) }
        val enTelefono = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
        val tubo = Build.VERSION.SDK_INT >= 33
        intentos = ArrayDeque(listOfNotNull(
            Intento(true, true).takeIf { enTelefono && tubo },
            Intento(false, true).takeIf { tubo },
            Intento(true, false).takeIf { enTelefono },
            Intento(false, false),
        ))
        siguiente()
    }

    private fun siguiente() {
        cierraTodo()
        val i = intentos.removeFirstOrNull() ?: return run { _oido.value = _oido.value.copy(error = SpeechRecognizer.ERROR_CLIENT); termina(null, SpeechRecognizer.ERROR_CLIENT, 0) }
        val r = if (i.enTelefono && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, idioma.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        var propio = false
        if (i.conTubo && Build.VERSION.SDK_INT >= 33) {
            val f = crear()
            if (f.abre()) {
                val (leer, escribir) = ParcelFileDescriptor.createPipe()
                tubo = ParcelFileDescriptor.AutoCloseOutputStream(escribir)
                intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, leer)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, f.frecuencia)
                captura(f)
                propio = true
            }
        }
        val oyente = Oyente(propio)
        r.setRecognitionListener(oyente)
        try { r.startListening(intent) } catch (_: Exception) { siguiente() }
    }

    private fun captura(f: FuenteAudio) {
        val e = Espectro(f.frecuencia)
        val b = ShortArray(256)
        val bytes = ByteArray(512)
        captura = ambito.launch(Dispatchers.IO) {
            val salida = tubo
            val corte = Corte(f.frecuencia, esperaInicio = esperaInicio)
            val maximo = f.frecuencia * 12
            val guardado = ShortArray(maximo)
            var lleno = 0
            try {
                while (isActive) {
                    val n = f.lee(b)
                    if (n < 0) break
                    if (lleno < maximo) {
                        val k = minOf(n, maximo - lleno); System.arraycopy(b, 0, guardado, lleno, k); lleno += k
                        // se publica cada ~250 ms y al final: copiarlo en cada bloque sería gastar por nada
                        if (lleno % 4096 < n) audio = guardado.copyOf(lleno)
                    }
                    if (e.mete(b, n)) espectro.value = e.actual
                    if (corte.mira(e.volumen, n)) {
                        if (!corte.hablo) nadieHablo = true
                        // ha hablado y lleva un rato callado: se cierra la tubería y el reconocedor termina ya
                        val fin = SystemClock.elapsedRealtime() - corte.callado
                        _oido.value = _oido.value.copy(finVoz = fin)
                        break
                    }
                    for (k in 0 until n) { bytes[2 * k] = b[k].toInt().toByte(); bytes[2 * k + 1] = (b[k].toInt() shr 8).toByte() }
                    salida?.write(bytes, 0, 2 * n)
                }
            } catch (_: Exception) {
                // tubería cerrada por el reconocedor o fuente cerrada: se acabó
            } finally {
                audio = guardado.copyOf(lleno)
                f.cierra()
                try { salida?.close() } catch (_: IOException) { }
            }
        }
    }

    private inner class Oyente(private val propio: Boolean) : RecognitionListener {
        private val e = Espectro()
        private var oyo = false
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() { oyo = true }
        override fun onRmsChanged(db: Float) { if (!propio) { e.soloVolumen((db + 2f) / 12f); espectro.value = e.actual } }
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() { if (_oido.value.finVoz == 0L) _oido.value = _oido.value.copy(finVoz = SystemClock.elapsedRealtime()) }
        override fun onPartialResults(r: Bundle?) { texto(r)?.let { _oido.value = _oido.value.copy(parcial = it) } }
        override fun onEvent(t: Int, p: Bundle?) {}
        override fun onResults(r: Bundle?) {
            val t = texto(r) ?: _oido.value.parcial
            cierraTodo()
            val fin = _oido.value.finVoz.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
            _oido.value = _oido.value.copy(final = t, finVoz = fin)
            termina(t.takeIf { it.isNotBlank() }, if (t.isBlank()) (if (nadieHablo) SpeechRecognizer.ERROR_SPEECH_TIMEOUT else SpeechRecognizer.ERROR_NO_MATCH) else null, fin)
        }
        override fun onError(codigo: Int) {
            val error = if (nadieHablo) SpeechRecognizer.ERROR_SPEECH_TIMEOUT else codigo
            // Si falla antes de oír nada por algo del reconocedor (no acepta la tubería, idioma sin descargar…), se prueba el siguiente
            val delReconocedor = error in setOf(SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_AUDIO, 12, 13, 14, SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
            if (!oyo && delReconocedor && intentos.isNotEmpty()) return siguiente()
            cierraTodo()
            _oido.value = _oido.value.copy(error = error)
            termina(null, error, 0)
        }
        private fun texto(r: Bundle?) = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
    }

    /** Graba hasta que se calla y lo reconoce la app misma. Sin resultados parciales: el texto llega entero al final. */
    private fun escuchaPropia(r: ReconocedorPropio, fuente: () -> FuenteAudio, alTerminar: (texto: String?, error: Int?, finVoz: Long) -> Unit) {
        val idi = idioma
        graba(fuente, esperaInicio) { pcm ->
            this.alTerminar = alTerminar
            if (pcm != null && pcm.isEmpty()) { _oido.value = _oido.value.copy(error = SpeechRecognizer.ERROR_SPEECH_TIMEOUT); return@graba termina(null, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, 0) }
            if (pcm == null) { _oido.value = _oido.value.copy(error = SpeechRecognizer.ERROR_AUDIO); return@graba termina(null, SpeechRecognizer.ERROR_AUDIO, 0) }
            audio = pcm
            val fin = SystemClock.elapsedRealtime()
            captura = ambito.launch(Dispatchers.Default) {
                val t = runCatching { r.transcribe(pcm, 16_000, idi) }.getOrNull().orEmpty()
                launch(Dispatchers.Main) {
                    _oido.value = _oido.value.copy(final = t, finVoz = fin)
                    termina(t.ifBlank { null }, if (t.isBlank()) SpeechRecognizer.ERROR_NO_MATCH else null, fin)
                }
            }
        }
    }

    private fun termina(t: String?, e: Int?, fin: Long) { val a = alTerminar; alTerminar = null; a?.invoke(t, e, fin) }

    private fun cierraTodo() {
        captura?.cancel(); captura = null
        try { tubo?.close() } catch (_: IOException) { }
        tubo = null
        rec?.run { try { cancel() } catch (_: Exception) { }; destroy() }
        rec = null
        espectro.value = FloatArray(32)
    }

    /**
     * Solo graba una frase, sin reconocerla (para dar de alta una voz): termina al callarse o a los 10 s.
     * [alTerminar] llega en el hilo principal con el audio, o null si no se pudo abrir el micrófono.
     * Con [esperaInicio], si en ese tiempo nadie habla, el audio llega vacío.
     */
    fun graba(fuente: () -> FuenteAudio = { Microfono() }, esperaInicio: Long = 0, alTerminar: (ShortArray?) -> Unit) {
        para()
        val f = fuente()
        if (!f.abre()) return alTerminar(null)
        captura = ambito.launch(Dispatchers.IO) {
            val e = Espectro(f.frecuencia)
            val corte = Corte(f.frecuencia, espera = 900, esperaInicio = esperaInicio)
            val b = ShortArray(256)
            val todo = ShortArray(f.frecuencia * 10)
            var n = 0
            try {
                while (isActive && n < todo.size) {
                    val k = f.lee(b)
                    if (k < 0) break
                    val c = minOf(k, todo.size - n)
                    System.arraycopy(b, 0, todo, n, c); n += c
                    if (e.mete(b, k)) espectro.value = e.actual
                    if (corte.mira(e.volumen, k)) break
                }
            } catch (_: Exception) {
            } finally { f.cierra() }
            espectro.value = FloatArray(32)
            val r = if (esperaInicio > 0 && !corte.hablo) ShortArray(0) else todo.copyOf(n)
            launch(Dispatchers.Main) { alTerminar(r) }
        }
    }

    /** Deja de escuchar sin resultado. */
    fun para() { alTerminar = null; intentos.clear(); cierraTodo() }
}
