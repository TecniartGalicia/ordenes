package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnclaTest {
    private val pantalla = Ancla.palabras("App: Tasks\n[1] text \"Buy milk\" (due Oct 15)\n[2] text \"Call Laura\" (high priority)\n- 7 tasks")

    @Test fun `datos de una respuesta`() {
        assertEquals(listOf("7"), Ancla.valores("Tienes 7 tareas."))
        assertEquals(listOf("Laura"), Ancla.valores("Sí. La tarea es llamar a Laura."))
        assertEquals(emptyList<String>(), Ancla.valores("True"))
    }

    @Test fun `lo que sale en pantalla vale`() {
        assertTrue(Ancla.anclada("Tienes 7 tareas", pantalla))
        assertTrue(Ancla.anclada("Buy milk, Call Laura", pantalla))
        assertTrue(Ancla.anclada("El 15 de octubre", pantalla))
    }

    @Test fun `sin datos no se juzga`() {
        assertTrue(Ancla.anclada("True", pantalla))
        assertTrue(Ancla.anclada("Sí, está activado", pantalla))
    }

    @Test fun `un numero o un nombre que no se vio es inventado`() {
        assertFalse(Ancla.anclada("Tienes 12 tareas", pantalla))
        assertFalse(Ancla.anclada("La primera es llamar a Marta", pantalla))
    }
}
