package com.argalla.ordenes.voz

import com.argalla.ordenes.memoria.Clase
import com.argalla.ordenes.memoria.Cofre
import com.argalla.ordenes.memoria.Recuerdo
import kotlin.math.sqrt

/** Saca la huella de voz de un trozo de audio PCM de 16 bits. Costura: el real usa sherpa-onnx; el de las pruebas, lo que se le dé. */
fun interface Extractor {
    fun huella(pcm: ShortArray, frecuencia: Int): FloatArray?
}

/** Una persona dada de alta: su huella media y cuántas frases la forman. */
data class Voz(val id: String, val nombre: String, val huella: FloatArray, val frases: Int)

/**
 * Quién habla. Lógica pura: los perfiles se guardan cifrados con el mismo cofre que la memoria,
 * en un apartado propio que no es de ningún perfil.
 */
class Huellas(private val cofre: Cofre, private val extractor: Extractor, private val umbral: Float = UMBRAL) {
    private var voces: MutableList<Voz>? = null

    private fun todas(): MutableList<Voz> = voces ?: cofre.lee(APARTADO).filter { it.clase == Clase.HUELLA }.map { r ->
        val p = r.valor.split('|')
        Voz(r.clave, r.ver, p[1].split(',').map(String::toFloat).toFloatArray(), p[0].toInt())
    }.toMutableList().also { voces = it }

    private fun guarda() = cofre.guarda(APARTADO, todas().mapIndexed { i, v ->
        Recuerdo(i + 1L, Clase.HUELLA, v.id, "${v.frases}|" + v.huella.joinToString(","), v.nombre, 0)
    })

    fun lista(): List<Voz> = todas().toList()
    val hayAlguna get() = todas().isNotEmpty()

    /** Da de alta (o amplía) una voz con varias frases. Devuelve false si el audio no servía. */
    fun alta(id: String, nombre: String, frases: List<ShortArray>, frecuencia: Int = 16_000): Boolean {
        val hs = frases.mapNotNull { extractor.huella(it, frecuencia) }
        if (hs.isEmpty()) return false
        val l = todas()
        val antes = l.firstOrNull { it.id == id }
        val suma = FloatArray(hs[0].size)
        antes?.let { v -> for (k in suma.indices) suma[k] += v.huella[k] * v.frases }
        hs.forEach { h -> for (k in suma.indices) suma[k] += normal(h)[k] }
        val n = hs.size + (antes?.frases ?: 0)
        l.removeAll { it.id == id }
        l += Voz(id, nombre, normal(suma), n)
        guarda()
        return true
    }

    fun borra(id: String) { if (todas().removeAll { it.id == id }) guarda() }

    /** La voz que habla en este audio, o null si no se parece lo bastante a ninguna. */
    fun quien(pcm: ShortArray, frecuencia: Int = 16_000): Pair<Voz?, Float> {
        val h = extractor.huella(pcm, frecuencia) ?: return null to 0f
        return quien(h)
    }

    fun quien(h: FloatArray): Pair<Voz?, Float> {
        val mejor = todas().map { it to parecido(h, it.huella) }.maxByOrNull { it.second } ?: return null to 0f
        return (if (mejor.second >= umbral) mejor.first else null) to mejor.second
    }

    companion object {
        const val APARTADO = "_voces"
        /** Parecido (coseno) a partir del cual se dice «eres tú». Medido con voces de prueba en la fase 4. */
        const val UMBRAL = 0.5f

        fun normal(v: FloatArray): FloatArray {
            val m = sqrt(v.fold(0f) { s, x -> s + x * x }).takeIf { it > 0f } ?: return v
            return FloatArray(v.size) { v[it] / m }
        }

        fun parecido(a: FloatArray, b: FloatArray): Float {
            val x = normal(a); val y = normal(b)
            var s = 0f
            for (i in x.indices) s += x[i] * y[i]
            return s
        }
    }
}
