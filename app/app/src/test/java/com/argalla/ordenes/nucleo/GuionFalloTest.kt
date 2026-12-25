package com.argalla.ordenes.nucleo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuionFalloTest {
    @Test fun unDoneQueDiceQueNoSePudoNoEsUnaTareaHecha() {
        for (t in listOf("I cannot create a note in Markor from the current Settings screen.", "I can\u2019t find the event", "The file holiday_photos.jpg was not found in the Podcasts folder.",
                "Unable to open the app", "No he podido borrar la nota", "No encuentro a Lucía en los contactos", "No se pudo abrir la app",
                "No se encontró el contacto", "No encontré el evento", "I wasn't able to find the file", "Sorry, I didn't find it", "El archivo no existe.",
                "La nota no existe", "Abrí Ajustes. No se puede cambiar desde aquí.", "The event doesn't exist", "No he encontrado la factura")) assertTrue(t, Guion.pareceFallo(t))
        for (t in listOf("Done: the note 2023_01_26_wise_yacht.md is created.", "Tu versión de Android es 17", "Hay 3 eventos el 28 de octubre", "Turned off Wi-Fi",
                "Tienes 2 mensajes de \"Failed delivery\"", "El último cargo es de Imposible Café, 12,40 €", "Hay 1 tarea: Unable to sleep (libro)")) assertFalse(t, Guion.pareceFallo(t))
    }

    @Test fun enUnaPantallaDePermisosSeDiceQueHayQueConcederlo() {
        val permiso = Vista("Settings", listOf(Elemento(0, "text", "All files access"), Elemento(1, "switch", "Allow access to manage all files", puesto = false)))
        val wifi = Vista("Settings", listOf(Elemento(1, "switch", "Wi-Fi", puesto = false)))
        val correo = Vista("Gmail", listOf(Elemento(0, "text", "Please grant permission to access the shared folder"), Elemento(1, "button", "Reply")))
        assertTrue(Guion.turno("crea una nota en Markor", emptyList(), permiso, 2, 12).contains("Note: this screen asks for a permission"))
        assertFalse(Guion.turno("apaga el wifi", emptyList(), wifi, 2, 12).contains("Note: this screen asks for a permission"))
        assertFalse(Guion.turno("lee el correo", emptyList(), correo, 2, 12).contains("Note: this screen asks for a permission"))
    }
}
