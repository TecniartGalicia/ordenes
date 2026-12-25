package com.argalla.ordenes.voz

import android.content.Context
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import kotlin.math.sqrt

/** La huella con CAM++ (assets/huella.onnx) dentro del teléfono. Se carga la primera vez que hace falta. */
class ExtractorSherpa(private val ctx: Context) : Extractor {
    private val ext by lazy { SpeakerEmbeddingExtractor(ctx.assets, SpeakerEmbeddingExtractorConfig(model = "huella.onnx", numThreads = 2, debug = false, provider = "cpu")) }

    @Synchronized
    override fun huella(pcm: ShortArray, frecuencia: Int): FloatArray? {
        val voz = soloVoz(pcm, frecuencia)
        if (voz.size < frecuencia * 6 / 10) return null // menos de 0,6 s de voz no da para saber quién es
        val s = ext.createStream()
        return try {
            s.acceptWaveform(FloatArray(voz.size) { voz[it] / 32768f }, frecuencia)
            s.inputFinished()
            if (ext.isReady(s)) ext.compute(s) else null
        } finally { s.release() }
    }

    companion object {
        /** Quita los silencios: tramos de 20 ms por debajo de −30 dB respecto al más fuerte. */
        fun soloVoz(pcm: ShortArray, frecuencia: Int): ShortArray {
            val t = frecuencia / 50
            val n = pcm.size / t
            if (n == 0) return pcm
            val e = DoubleArray(n) { i -> var s = 0.0; for (k in i * t until (i + 1) * t) s += pcm[k].toDouble() * pcm[k]; sqrt(s / t) }
            val umbral = (e.maxOrNull() ?: 0.0) * 0.0316
            val out = ArrayList<Short>(pcm.size)
            for (i in 0 until n) if (e[i] > umbral && e[i] > 60) for (k in i * t until (i + 1) * t) out += pcm[k]
            return out.toShortArray()
        }
    }
}
