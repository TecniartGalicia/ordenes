package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Test

class AgendaTest {
    private data class F(val nombre: String, val fav: Boolean = false)
    private fun encaja(dicho: String, vararg l: F) = Agenda.encaja(dicho, l.toList(), { it.nombre }, { it.fav }).map { it.nombre }

    private val agenda = arrayOf(
        F("Marina (Jimena)"), F("Jimena Gim24"), F("Jimena Castro"), F("Yoga Jimena"), F("Jime", fav = true), F("Jimenez"), F("Pedro Vilas López"),
    )

    @Test fun `quien se llama exactamente asi va solo`() {
        assertEquals(listOf("Jime"), encaja("Jime", *agenda))
        assertEquals(listOf("Jime"), encaja("a Jime", *agenda))
    }

    @Test fun `favoritas primero y el apodo tambien vale`() {
        // «Jime» es el apodo de «Jimena», y es favorita: sale la primera
        assertEquals(listOf("Jime", "Marina (Jimena)", "Jimena Gim24", "Jimena Castro", "Yoga Jimena"), encaja("a Jimena", *agenda))
    }

    @Test fun `palabras seguidas del nombre`() {
        assertEquals(listOf("Pedro Vilas López"), encaja("Pedro Vilas", *agenda))
        assertEquals(emptyList<String>(), encaja("Pedro López", *agenda))
    }

    @Test fun `un apodo de dos letras no cuenta`() {
        assertEquals(emptyList<String>(), encaja("Jimena", F("Lo")))
    }
}
