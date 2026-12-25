package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvisosTest {
    private fun a(app: String, quien: String, texto: String) = AvisoLeido(app, quien, texto)

    @Test fun `uno solo se dice como una frase`() {
        assertEquals("Tienes un aviso de Instagram. Ana: Hola", Avisos.cuenta(listOf(a("Instagram", "Ana", "Hola")), Idioma.ES))
        assertEquals("You have one notification from Instagram. Ana: Hola", Avisos.cuenta(listOf(a("Instagram", "Ana", "Hola")), Idioma.EN))
    }

    @Test fun `los de la misma persona se juntan`() {
        assertEquals(
            "Tienes 2 avisos de Instagram, los dos de Ana: Hola; ¿Vienes?",
            Avisos.cuenta(listOf(a("Instagram", "Ana", "Hola"), a("Instagram", "Ana", "¿Vienes?")), Idioma.ES),
        )
    }

    @Test fun `de varias apps dice cuantos de cada una`() {
        val t = Avisos.cuenta(listOf(a("Instagram", "Ana", "Hola"), a("Gmail", "Luis", "Factura"), a("Instagram", "Eva", "Foto")), Idioma.ES)
        assertEquals("Tienes 3 avisos: 2 de Instagram y 1 de Gmail. Instagram: Ana: Hola; Eva: Foto. Gmail: Luis: Factura", t)
    }

    @Test fun `con muchos lee cinco y dice cuantos quedan`() {
        val t = Avisos.cuenta((1..8).map { a("Gmail", "P$it", "Texto $it") }, Idioma.ES)
        assertTrue(t, t.startsWith("Tienes 8 avisos de Gmail"))
        assertTrue(t, "Texto 5" in t && "Texto 6" !in t)
        assertTrue(t, t.endsWith("Y 3 más."))
    }

    @Test fun `no repite el nombre de la app como si fuera una persona`() {
        assertEquals("Tienes un aviso de Reloj. Alarma perdida", Avisos.cuenta(listOf(a("Reloj", "Reloj", "Alarma perdida")), Idioma.ES))
        assertEquals("Tienes un aviso de Reloj. Alarma perdida", Avisos.cuenta(listOf(a("Reloj", "", "Alarma perdida")), Idioma.ES))
    }
}
