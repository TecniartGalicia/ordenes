package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El agente en chats y al leer (plan de conversación, C2, C3 y D1). Las pantallas son del registro del S25 del 23-12. */
class GuionAgenteTest {
    companion object {
        val whatsappGrupo = Vista("WhatsApp", listOf(
            Elemento(1, "button", "Atrás"), Elemento(2, "button", "Imagen del grupo"), Elemento(3, "button", "#losdelbarrio, Alba, Blanca Ruiz, Elena, Jime, Tú"),
            Elemento(4, "icon", "Menú de llamadas"), Elemento(5, "icon", "Más opciones"), Elemento(13, "icon", "Emojis, GIF y stickers"),
            Elemento(14, "field", "Hola", pista = "Mensaje", enfocado = true), Elemento(15, "icon", "Adjuntar"), Elemento(16, "icon", "Enviar"),
        ))
        val instagramChat = Vista("Instagram", listOf(
            Elemento(1, "icon", "Regresar"), Elemento(2, "button", "Vilas"), Elemento(3, "button", "vilas_04"), Elemento(4, "icon", "Llamada de audio"),
            Elemento(5, "icon", "Videollamada"), Elemento(6, "button", ""), Elemento(7, "icon", "Reenviar mensaje"), Elemento(0, "text", "17:22"),
            Elemento(9, "icon", "Cámara"), Elemento(10, "field", "", pista = "Envía un mensaje…"), Elemento(11, "icon", "Mensaje de voz, mantén pulsado para grabar"),
        ))
        val instagramBuscar = Vista("Instagram", listOf(Elemento(15, "field", "", pista = "Buscar con Meta AI"), Elemento(18, "button", "Inicio")))
    }

    @Test fun `reconoce el campo donde se escribe un mensaje`() {
        assertTrue(Guion.esCampoDeMensaje(whatsappGrupo.elemento(14)!!))
        assertTrue(Guion.esCampoDeMensaje(instagramChat.elemento(10)!!))
        assertFalse(Guion.esCampoDeMensaje(instagramBuscar.elemento(15)!!))
        assertFalse(Guion.esCampoDeMensaje(whatsappGrupo.elemento(16)!!))
    }

    @Test fun `en un mensaje solo se escribe lo que dijo el duenno`() {
        // 23-12: escribió una plantilla con corchetes en un grupo de WhatsApp
        assertFalse(Guion.textoPermitido("Hola, ¿podrías por favor pedirme [lo que necesites]?", "escribe un mensaje pidió algo para mí", emptyList()))
        assertFalse(Guion.textoPermitido("Hola Pedro, ¿qué tal estás?", "escríbele a Pedro", emptyList()))
        assertTrue(Guion.textoPermitido("este eres tú", "escríbele a Pedro vilas este eres tú", emptyList()))
        assertTrue(Guion.textoPermitido("Llego tarde.", "escríbele a Pedro", listOf("llego tarde")))
        assertFalse(Guion.textoPermitido("{nombre}", "escribe nombre", emptyList()))
    }

    @Test fun `ve el chat abierto que pide la orden`() {
        // 23-12: con el chat de Vilas abierto salió de él y escribió en otro
        assertEquals("Vilas" to 10, Guion.chatAbierto(instagramChat, "escríbele a Pedro vilas este eres tú"))
        assertNull(Guion.chatAbierto(whatsappGrupo, "escribe un mensaje pidió algo para mí"))
        assertNull(Guion.chatAbierto(instagramBuscar, "busca a Jimena"))
    }

    @Test fun `el chat abierto tiene que ser el de la orden entero`() {
        val pedroLopez = Vista("WhatsApp", listOf(Elemento(1, "button", "Atrás"), Elemento(2, "button", "Pedro López"), Elemento(3, "icon", "Más opciones"), Elemento(9, "field", "", pista = "Mensaje")))
        assertNull(Guion.chatAbierto(pedroLopez, "manda a Pedro Vilas que llego"))
        assertEquals("Pedro López" to 9, Guion.chatAbierto(pedroLopez, "escríbele a Pedro López que llego"))
        assertNull(Guion.chatAbierto(whatsappGrupo, "mándale un mensaje a Jime"))
    }
}
