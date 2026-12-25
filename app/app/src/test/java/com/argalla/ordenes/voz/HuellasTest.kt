package com.argalla.ordenes.voz

import com.argalla.ordenes.memoria.CofreDePrueba
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HuellasTest {
    /** El «audio» de prueba lleva la huella en sus primeras muestras. */
    private val falso = Extractor { pcm, _ -> if (pcm.size < 3) null else floatArrayOf(pcm[0].toFloat(), pcm[1].toFloat(), pcm[2].toFloat()) }
    private fun voz(a: Int, b: Int, c: Int) = shortArrayOf(a.toShort(), b.toShort(), c.toShort())
    private val cofre = CofreDePrueba()

    @Test fun altaYReconocimiento() {
        val h = Huellas(cofre, falso)
        assertFalse(h.hayAlguna)
        assertTrue(h.alta("dueno", "Andrés", listOf(voz(10, 1, 0), voz(9, 2, 0), voz(10, 0, 1))))
        assertEquals("dueno", h.quien(voz(10, 1, 1)).first?.id)
        // muy distinta: nadie
        assertNull(h.quien(voz(0, 0, 10)).first)
    }

    @Test fun dosPersonasSeDistinguen() {
        val h = Huellas(cofre, falso)
        h.alta("dueno", "Andrés", listOf(voz(10, 0, 0)))
        h.alta("p1", "Carmen", listOf(voz(0, 10, 0)))
        assertEquals("dueno", h.quien(voz(9, 2, 0)).first?.id)
        assertEquals("p1", h.quien(voz(2, 9, 0)).first?.id)
    }

    @Test fun seGuardaCifradoAparteYSeBorra() {
        Huellas(cofre, falso).alta("dueno", "Andrés", listOf(voz(10, 0, 0)))
        assertTrue(cofre.guardado.containsKey(Huellas.APARTADO))
        val otra = Huellas(cofre, falso)
        assertEquals(listOf("Andrés"), otra.lista().map { it.nombre })
        otra.borra("dueno")
        assertFalse(Huellas(cofre, falso).hayAlguna)
    }

    @Test fun ampliarUnaVozMantieneLaMedia() {
        val h = Huellas(cofre, falso)
        h.alta("dueno", "Andrés", listOf(voz(10, 0, 0)))
        h.alta("dueno", "Andrés", listOf(voz(0, 10, 0)))
        assertEquals(2, h.lista().single().frases)
        assertEquals(0.707f, h.lista().single().huella[0], 0.01f)
    }

    @Test fun audioQueNoSirveNoDaDeAlta() {
        assertFalse(Huellas(cofre, falso).alta("dueno", "Andrés", listOf(ShortArray(1))))
    }

    @Test fun soloVozQuitaElSilencio() {
        val pcm = ShortArray(16_000) { if (it in 4_000 until 8_000) (if (it % 2 == 0) 8000 else -8000).toShort() else 0 }
        // por tramos de 20 ms (320 muestras): el tramo que mezcla voz y silencio se queda
        assertTrue(ExtractorSherpa.soloVoz(pcm, 16_000).size in 4_000..4_320)
    }
}
