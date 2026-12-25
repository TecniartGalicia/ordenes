package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiloTest {
    @Test fun `apunta en orden y con la app solo cuando cambia`() {
        val h = Hilo()
        h.dueno("abre Instagram", "", 0)
        h.hizo("open_app {app: Instagram}", 10)
        h.asistente("Instagram, abierta.", 20)
        h.dueno("revisa mis notificaciones", "Instagram", 30)
        h.dueno("ábrelas", "Instagram", 40)
        assertEquals(
            "owner: abre Instagram\ndid: open_app {app: Instagram}\nassistant: Instagram, abierta.\n" +
                "[in Instagram] owner: revisa mis notificaciones\nowner: ábrelas",
            h.comoTexto(50),
        )
    }

    @Test fun `caduca a los cinco minutos sin hablar`() {
        val h = Hilo()
        h.dueno("pon un temporizador de 10 minutos", "", 0)
        h.asistente("Temporizador de 10 minutos.", 1_000)
        assertTrue(h.hay(200_000))
        // una charla viva no caduca a medias: lo antiguo sigue mientras se siga hablando
        h.dueno("añade leche a la lista", "", 250_000)
        assertTrue(h.comoTexto(400_000).startsWith("owner: pon un temporizador"))
        assertFalse(h.hay(250_000 + 300_001))
        assertEquals("", h.comoTexto(250_000 + 300_001))
    }

    @Test fun `no pasa del tope`() {
        val h = Hilo(tope = 3)
        (1..5).forEach { h.dueno("orden $it", "", it.toLong()) }
        assertEquals("owner: orden 3\nowner: orden 4\nowner: orden 5", h.comoTexto(10))
    }

    @Test fun `corta los textos largos`() {
        val h = Hilo()
        h.asistente("x".repeat(500), 0)
        assertEquals("assistant: " + "x".repeat(200), h.comoTexto(1))
    }

    @Test fun `sabe si algo de lo hablado era de una app reservada`() {
        val h = Hilo()
        h.dueno("abre santander", "", 0)
        assertFalse(h.reservado(1))
        h.asistente("Saldo 1.200 €", 2, reservado = true)
        assertTrue(h.reservado(3))
        h.olvida()
        assertFalse(h.reservado(4))
    }

    @Test fun `olvida lo borra todo`() {
        val h = Hilo()
        h.dueno("hola", "", 0)
        h.olvida()
        assertFalse(h.hay(1))
    }
}
