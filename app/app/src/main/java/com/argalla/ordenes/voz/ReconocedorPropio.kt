package com.argalla.ordenes.voz

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineCanaryModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File
import java.util.Locale

/**
 * Reconocer la voz dentro de la app, sin el reconocedor del teléfono (plan del asistente, fase 5). Usa sherpa-onnx, que ya va en la
 * app para la huella de voz, con uno de estos modelos (licencia CC-BY-4.0), copiados aparte como el del agente:
 *  - `parakeet/`: Parakeet TDT 0.6b v3 int8 (~670 MB), castellano e inglés con el mismo modelo.
 *  - `canary/`: Canary 180m flash int8 (~200 MB), para teléfonos con menos memoria.
 * Está apagado por defecto: se enciende para compararlo con el del teléfono con los mismos audios (`--es voz propia`).
 */
class ReconocedorPropio(private val dir: File) {
    private var rec: OfflineRecognizer? = null
    private var tipo = ""
    private var lengua = ""

    val hay get() = File(dir, "parakeet/encoder.int8.onnx").exists() || File(dir, "canary/encoder.int8.onnx").exists()

    @Synchronized
    fun transcribe(pcm: ShortArray, frecuencia: Int, idioma: Locale): String {
        val r = prepara(idioma.language)
        val s = r.createStream()
        try {
            s.acceptWaveform(FloatArray(pcm.size) { pcm[it] / 32768f }, frecuencia)
            r.decode(s)
            return r.getResult(s).text.trim()
        } finally { s.release() }
    }

    private fun prepara(lang: String): OfflineRecognizer {
        val p = File(dir, "parakeet")
        if (File(p, "encoder.int8.onnx").exists()) {
            rec?.takeIf { tipo == "parakeet" }?.let { return it }
            tipo = "parakeet"
            return OfflineRecognizer(null, OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 128),
                modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(encoder = "$p/encoder.int8.onnx", decoder = "$p/decoder.int8.onnx", joiner = "$p/joiner.int8.onnx"),
                    tokens = "$p/tokens.txt", numThreads = 4, modelType = "nemo_transducer",
                ),
            )).also { rec = it }
        }
        // Canary necesita saber el idioma: se cambia la configuración en vez de tener dos modelos cargados
        val c = File(dir, "canary")
        val l = if (lang == "es") "es" else "en"
        val conf = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 128),
            modelConfig = OfflineModelConfig(
                canary = OfflineCanaryModelConfig(encoder = "$c/encoder.int8.onnx", decoder = "$c/decoder.int8.onnx", srcLang = l, tgtLang = l, usePnc = true),
                tokens = "$c/tokens.txt", numThreads = 4,
            ),
        )
        val r = rec?.takeIf { tipo == "canary" } ?: OfflineRecognizer(null, conf).also { rec = it; tipo = "canary"; lengua = l }
        if (lengua != l) { r.setConfig(conf); lengua = l }
        return r
    }

    @Synchronized
    fun suelta() { rec?.release(); rec = null; tipo = "" }
}
