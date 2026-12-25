package com.argalla.ordenes.voz

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/**
 * Contesta en voz alta con la voz del teléfono.
 * La respuesta se sintetiza a un fichero y la reproduce la app: así el espectro se dibuja con el mismo audio que suena,
 * con cualquier motor de voz (el de Google no entrega su audio mientras habla).
 */
class Habla(private val ctx: Context, private val ambito: CoroutineScope) {
    val espectro = MutableStateFlow(FloatArray(32))
    private var lista = false
    private val tts = TextToSpeech(ctx.applicationContext) { lista = it == TextToSpeech.SUCCESS }
    private var suena: Job? = null
    private var pista: AudioTrack? = null
    private var alAcabar: (() -> Unit)? = null
    private var n = 0
    @Volatile private var actual: String? = null
    /** Uno por frase: al cortar una con la siguiente, el que se borra no es el que se está escribiendo. */
    private fun fichero(id: String) = File(ctx.cacheDir, "respuesta-$id.wav")

    init {
        // lo que quedara de una vez anterior (la app se cerró hablando)
        ctx.cacheDir.listFiles { f -> f.name.startsWith("respuesta") && f.name.endsWith(".wav") }?.forEach { it.delete() }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { ambito.launch(Dispatchers.Main) { if (id == actual) reproduce(id!!) else id?.let { fichero(it).delete() } } }
            @Deprecated("API antigua") override fun onError(id: String?) = acaba(id)
            override fun onError(id: String?, codigo: Int) = acaba(id)
            override fun onStop(id: String?, interrumpido: Boolean) = acaba(id)
        })
    }

    /** Dice el texto; [alAcabar] se llama en el hilo principal cuando termina (o si no puede hablar). */
    fun di(texto: String, idioma: Locale, alAcabar: () -> Unit) {
        calla()
        this.alAcabar = alAcabar
        val id = "r${n++}"
        actual = id
        if (!lista || texto.isBlank()) return acaba(id)
        if (tts.isLanguageAvailable(idioma) >= TextToSpeech.LANG_AVAILABLE) tts.language = idioma
        if (tts.synthesizeToFile(texto, null, fichero(id), id) != TextToSpeech.SUCCESS) acaba(id)
    }

    private fun reproduce(id: String) {
        suena = ambito.launch(Dispatchers.IO) {
            val f = fichero(id)
            val w = FicheroWav(f, comoMicrofono = false)
            if (!runCatching { w.abre() }.getOrDefault(false)) { f.delete(); return@launch acaba(id) }
            val sr = w.frecuencia
            val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val p = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(maxOf(min, 4096)).setTransferMode(AudioTrack.MODE_STREAM).build()
            pista = p
            val e = Espectro(sr)
            val b = ShortArray(256)
            var escritas = 0
            try {
                p.play()
                while (isActive) {
                    val k = w.lee(b)
                    if (k < 0) break
                    // sin bloquear: así se puede cortar en cualquier momento; el ritmo lo marca el búfer lleno
                    var hecho = 0
                    while (hecho < k && isActive) {
                        val r = p.write(b, hecho, k - hecho, AudioTrack.WRITE_NON_BLOCKING)
                        if (r < 0) throw IllegalStateException("pista $r")
                        if (r == 0) delay(5) else hecho += r
                    }
                    escritas += k
                    if (e.mete(b, k)) espectro.value = e.actual
                }
                // esperar a que suene lo que queda en el búfer
                while (isActive && p.playbackHeadPosition < escritas) delay(20)
            } catch (_: Exception) {
            } finally {
                w.cierra()
                // lo que se ha dicho no se queda en el disco
                f.delete()
                try { p.stop() } catch (_: Exception) { }
                p.release()
                if (pista === p) pista = null
            }
            acaba(id)
        }
    }

    /** Solo cuenta el final de lo que se está diciendo ahora: el de una frase cortada llega tarde y se ignora. */
    private fun acaba(id: String?) {
        ambito.launch(Dispatchers.Main) {
            id?.let { fichero(it).delete() }
            if (id != actual) return@launch
            actual = null
            espectro.value = FloatArray(32)
            val a = alAcabar; alAcabar = null
            a?.invoke()
        }
    }

    fun calla() {
        // también si aún no había empezado a sonar: lo dicho no se queda en el disco
        actual?.let { fichero(it).delete() }
        alAcabar = null; actual = null
        if (lista) tts.stop()
        suena?.cancel(); suena = null
        pista?.let { try { it.pause(); it.flush() } catch (_: Exception) { } }
        espectro.value = FloatArray(32)
    }
}
