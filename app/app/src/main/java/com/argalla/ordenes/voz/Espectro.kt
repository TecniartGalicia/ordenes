package com.argalla.ordenes.voz

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Convierte audio PCM de 16 bits en bandas de 0 a 1 para dibujar.
 * Se le van dando bloques de cualquier tamaño; cada vez que junta [N] muestras nuevas
 * por encima de la mitad de la ventana, calcula otra vez las bandas.
 */
class Espectro(private val frecuencia: Int = 16_000, val bandas: Int = 32, private val desde: Double = 80.0, private val hasta: Double = 5_000.0) {
    private val ventana = DoubleArray(N) { 0.5 - 0.5 * cos(2 * PI * it / (N - 1)) }
    private val anillo = ShortArray(N)
    private var pos = 0
    private var lleno = 0
    private var nuevas = 0
    private val re = DoubleArray(N)
    private val im = DoubleArray(N)
    private val suave = FloatArray(bandas)

    /** Qué casillas de la FFT caen en cada banda, repartidas en escala logarítmica. */
    private val limites: IntArray = IntArray(bandas + 1) { i ->
        val f = desde * (hasta / desde).pow(i.toDouble() / bandas)
        (f * N / frecuencia).toInt().coerceIn(1, N / 2)
    }

    /** Las bandas actuales, de 0 (silencio) a 1. */
    val actual: FloatArray get() = suave.copyOf()

    /** Volumen del último bloque, de 0 a 1. */
    var volumen = 0f; private set

    /** Devuelve true si las bandas han cambiado. */
    fun mete(pcm: ShortArray, n: Int = pcm.size): Boolean {
        var cambio = false
        var suma = 0.0
        for (i in 0 until n) {
            val s = pcm[i]
            suma += s.toDouble() * s
            anillo[pos] = s
            pos = (pos + 1) % N
            if (lleno < N) lleno++
            if (++nuevas >= N / 2 && lleno == N) { calcula(); nuevas = 0; cambio = true }
        }
        if (n > 0) volumen = (20 * log10(max(sqrt(suma / n), 1.0)) / 90).toFloat().coerceIn(0f, 1f)
        return cambio
    }

    /** Para cuando no hay audio con frecuencias (solo el volumen que da el reconocedor del sistema). */
    fun soloVolumen(v: Float) {
        volumen = v.coerceIn(0f, 1f)
        for (b in 0 until bandas) {
            val forma = (0.55f + 0.45f * sin(b * 0.9f + v * 7f)) * (1f - b.toFloat() / bandas * 0.6f)
            suave[b] = sube(suave[b], volumen * forma)
        }
    }

    fun calma() { suave.fill(0f); volumen = 0f; lleno = 0; nuevas = 0; pos = 0 }

    private fun calcula() {
        for (i in 0 until N) { re[i] = anillo[(pos + i) % N] / 32768.0 * ventana[i]; im[i] = 0.0 }
        fft(re, im)
        for (b in 0 until bandas) {
            var e = 0.0
            val a = limites[b]
            val z = max(limites[b + 1], a + 1)
            for (k in a until z) e = max(e, re[k] * re[k] + im[k] * im[k])
            // −70 dB → 0, −10 dB → 1
            val db = 10 * log10(e + 1e-12) - 20 * log10(N / 4.0)
            suave[b] = sube(suave[b], ((db + 70) / 60).toFloat().coerceIn(0f, 1f))
        }
    }

    /** Sube deprisa y baja despacio: así se lee la voz y no parpadea. */
    private fun sube(viejo: Float, nuevo: Float) = if (nuevo > viejo) viejo + (nuevo - viejo) * 0.7f else viejo + (nuevo - viejo) * 0.18f

    companion object {
        const val N = 512

        /** FFT radix 2 en sitio. */
        fun fft(re: DoubleArray, im: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
            }
            var len = 2
            while (len <= n) {
                val ang = -2 * PI / len
                val wr = cos(ang); val wi = sin(ang)
                var i = 0
                while (i < n) {
                    var cr = 1.0; var ci = 0.0
                    for (k in 0 until len / 2) {
                        val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                        val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                        re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                        re[i + k] += ar; im[i + k] += ai
                        val t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t
                    }
                    i += len
                }
                len = len shl 1
            }
        }

        /** En qué banda cae una frecuencia (para las pruebas). */
        fun banda(f: Double, bandas: Int = 32, desde: Double = 80.0, hasta: Double = 5_000.0) = (ln(f / desde) / ln(hasta / desde) * bandas).toInt()
    }
}
