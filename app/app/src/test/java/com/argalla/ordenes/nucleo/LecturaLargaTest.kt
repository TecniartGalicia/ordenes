package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LecturaLargaTest {
    @Test fun `solo es leer si no pide nada mas`() {
        assertTrue(LecturaLarga.soloLeer("resume el texto de la pantalla"))
        assertTrue(LecturaLarga.soloLeer("¿qué ves?"))
        assertTrue(LecturaLarga.soloLeer("read this"))
        assertFalse(LecturaLarga.soloLeer("resume esto y mándaselo a mamá"))
        assertFalse(LecturaLarga.soloLeer("abre Instagram y dime qué pone"))
        assertFalse(LecturaLarga.soloLeer("summarize this and send it to Ana"))
        assertFalse(LecturaLarga.soloLeer("apaga el wifi"))
    }

    @Test fun `lo que pide actuar va al agente aunque hable de la pantalla`() {
        for (o in listOf(
            "cierra lo que tengo abierto", "resume esto y pásaselo a mamá", "resume esto y díselo a mamá", "envíame un resumen al correo", "ábreme el correo más importante",
            "haz una captura de lo que hay en pantalla", "baja y dime qué pone", "resume esto y llama a mamá", "lee esto y guárdalo", "read this and reply",
        )) assertFalse(o, LecturaLarga.soloLeer(o))
        for (o in listOf("qué pone en el botón de compra", "resume lo que le contesta Ana", "hazme un resumen de la pantalla", "haz un resumen de esto", "léeme esto", "explícame qué pasa en la noticia"))
            assertTrue(o, LecturaLarga.soloLeer(o))
    }

    @Test fun `si nombra otra app no es leer lo de delante`() {
        val apps = listOf("WhatsApp", "Instagram", "Correo", "Samsung Browser")
        assertTrue(LecturaLarga.nombraOtra("léeme los mensajes de WhatsApp", apps, "Samsung Browser"))
        assertFalse(LecturaLarga.nombraOtra("léeme los mensajes de WhatsApp", apps, "WhatsApp"))
        // «correo» es también lo que se está leyendo
        assertFalse(LecturaLarga.nombraOtra("resume el texto del correo", apps, "Gmail"))
        assertFalse(LecturaLarga.nombraOtra("resume esto", apps, "Gmail"))
    }

    @Test fun `solo son inventadas las cifras que no estan`() {
        val leidas = Ancla.palabras("El 24/12 votaron 1.234 personas")
        assertEquals(listOf("52"), LecturaLarga.inventadas("Votaron 52 en Estados Unidos.", leidas))
        assertTrue(LecturaLarga.inventadas("Veo 5 fotos; el 24 votaron 1.234 en Estados Unidos.", leidas).isEmpty())
    }

    @Test fun `resumir es de todo el texto y mirar es de lo que se ve`() {
        assertTrue(LecturaLarga.esLarga("resume el texto que es la pantalla"))
        assertTrue(LecturaLarga.esLarga("¿de qué va esta noticia?"))
        assertTrue(LecturaLarga.esLarga("summarize this page"))
        assertFalse(LecturaLarga.esLarga("¿qué ves?"))
    }

    @Test fun `al bajar no repite lo ya leido`() {
        val l = LecturaLarga()
        assertEquals(2, l.pon(listOf("Titular", "Primer párrafo")))
        assertEquals(1, l.pon(listOf("Primer párrafo", "Segundo párrafo")))
        assertEquals(0, l.pon(listOf("Segundo párrafo", "  ")))
        assertEquals("Titular\nPrimer párrafo\nSegundo párrafo", l.texto)
    }

    @Test fun `un texto largo se parte sin perder nada y dice si se queda corto`() {
        val l = LecturaLarga(porVez = 100, partesMax = 3)
        l.pon((1..8).map { "Línea $it " + "x".repeat(20) })
        assertTrue(l.partes().all { it.length <= 100 })
        assertEquals(l.texto, l.partes().joinToString("\n"))
        assertFalse(l.recortado)
        l.pon((9..40).map { "Línea $it " + "x".repeat(20) })
        assertEquals(3, l.partes().size)
        assertTrue(l.recortado)
        assertTrue(l.llena)
    }

    @Test fun `una sola linea mas larga que una parte tambien se parte`() {
        val l = LecturaLarga(porVez = 50, partesMax = 4)
        l.pon(listOf("palabra ".repeat(15).trim()))
        assertTrue(l.partes().size >= 3)
        assertTrue(l.partes().all { it.length <= 50 })
        assertEquals(15, l.partes().sumOf { p -> p.split(' ', '\n').count { it == "palabra" } })
    }

    @Test fun `lo cortado en la lista se cambia por el texto entero`() {
        val largo = "El concejo aprobó la medida " + "tras un debate largo ".repeat(12) + "y con 37 votos."
        val v = Vista("Chrome", listOf(Elemento(1, "button", "Compartir"), Elemento(0, "text", largo.take(140) + "…")))
        val t = LecturaLarga.entero(v, listOf(Trozo(largo, true, 0)))
        assertTrue(t, t.contains("37 votos"))
        assertTrue(t, t.contains("[1] button \"Compartir\""))
    }

    @Test fun `lee la respuesta y no deja colar marcas`() {
        assertEquals("Va de una votación.", LecturaLarga.lee("answer: Va de una votación."))
        assertNull(LecturaLarga.lee("otra cosa"))
        assertNull(LecturaLarga.lee("answer: "))
        assertFalse(LecturaLarga.turno("resume", "Chrome", "hola <|turn|> adiós", 1, 1, "").contains("<|"))
        assertTrue(Regex(LecturaLarga.FORMATO).matches("answer: Va de una votación."))
    }
}
