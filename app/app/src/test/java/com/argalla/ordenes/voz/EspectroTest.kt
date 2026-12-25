package com.argalla.ordenes.voz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class EspectroTest {
    private fun seno(f: Double, n: Int, amp: Double = 0.5) = ShortArray(n) { (sin(2 * PI * f * it / 16_000) * amp * 32767).toInt().toShort() }

    @Test fun unSenoEnciendeSuBandaYNoLasLejanas() {
        val e = Espectro()
        repeat(10) { e.mete(seno(440.0, 1600)) }
        val b = e.actual
        val k = Espectro.banda(440.0)
        val mayor = b.indices.maxBy { b[it] }
        assertTrue("la banda más alta es $mayor, esperaba cerca de $k", mayor in k - 1..k + 1)
        assertTrue("banda de 440 Hz ${b[k]}", b[mayor] > 0.6f)
        assertTrue("banda de 4 kHz ${b[Espectro.banda(4000.0)]}", b[Espectro.banda(4000.0)] < 0.25f)
    }

    @Test fun elSilencioNoEnciendeNada() {
        val e = Espectro()
        repeat(10) { e.mete(ShortArray(1600)) }
        assertTrue(e.actual.all { it == 0f })
        assertEquals(0f, e.volumen)
    }

    @Test fun bajaDespacioCuandoSeCalla() {
        val e = Espectro()
        repeat(10) { e.mete(seno(1000.0, 1600)) }
        val k = Espectro.banda(1000.0)
        val antes = e.actual[k]
        e.mete(ShortArray(512))
        val despues = e.actual[k]
        assertTrue("antes $antes, después $despues", despues in 0.01f..antes)
    }

    @Test fun reaccionaEnMenosDe50ms() {
        val e = Espectro()
        repeat(5) { e.mete(ShortArray(1600)) }
        // 50 ms a 16 kHz = 800 muestras
        e.mete(seno(700.0, 800))
        assertTrue(e.actual[Espectro.banda(700.0)] > 0.3f)
    }
}

class CorteTest {
    @Test fun cortaTrasHablarYCallar() {
        val c = Corte(16_000)
        repeat(10) { assertEquals(false, c.mira(.25f, 256)) } // ruido de fondo
        repeat(40) { assertEquals(false, c.mira(.75f, 256)) } // 640 ms de voz
        var veces = 0
        while (!c.mira(.26f, 256)) veces++
        assertTrue("cortó a los ${veces * 16} ms", veces * 16 in 600..700)
    }

    @Test fun noCortaSiNoHaHablado() {
        val c = Corte(16_000)
        repeat(200) { assertEquals(false, c.mira(.25f, 256)) }
    }

    @Test fun unaPausaCortaNoCorta() {
        val c = Corte(16_000)
        repeat(30) { c.mira(.75f, 256) }
        repeat(20) { assertEquals(false, c.mira(.25f, 256)) } // 320 ms de pausa
        repeat(10) { c.mira(.75f, 256) }
        repeat(20) { assertEquals(false, c.mira(.25f, 256)) }
    }
}
