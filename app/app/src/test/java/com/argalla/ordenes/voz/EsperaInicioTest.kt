package com.argalla.ordenes.voz

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EsperaInicioTest {
    // bloques de 100 ms
    private fun Corte.oye(volumen: Float, ms: Int): Boolean { repeat(ms / 100) { if (mira(volumen, 1_600)) return true }; return false }

    @Test fun `en silencio se rinde a los seis segundos y dice que nadie hablo`() {
        val c = Corte(16_000, esperaInicio = 6_000)
        assertFalse(c.oye(.1f, 5_900))
        assertTrue(c.oye(.1f, 200))
        assertFalse(c.hablo)
    }

    @Test fun `si se empieza a hablar no se corta por el limite`() {
        val c = Corte(16_000, esperaInicio = 2_000)
        c.oye(.1f, 1_500)
        assertFalse(c.oye(.9f, 3_000))
        assertTrue(c.hablo)
        assertTrue(c.oye(.1f, 700))
    }

    @Test fun `un ruido suelto no deja el microfono abierto`() {
        val c = Corte(16_000, esperaInicio = 6_000)
        c.oye(.1f, 1_000); c.oye(.9f, 100)
        assertTrue(c.oye(.1f, 5_100))
        assertFalse(c.hablo)
    }

    @Test fun `sin limite sigue esperando`() = assertFalse(Corte(16_000).oye(.1f, 20_000))
}
