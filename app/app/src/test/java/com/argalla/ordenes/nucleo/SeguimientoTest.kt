package com.argalla.ordenes.nucleo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeguimientoTest {
    @Test fun `sigue escuchando tras contestar`() {
        assertTrue(Seguimiento.vale(listOf(Accion("set_timer"))))
        assertTrue(Seguimiento.vale(listOf(Accion("read_messages"))))
    }

    @Test fun `no abre el microfono encima de musica, una llamada, la camara o el telefono bloqueado`() {
        for (n in listOf("play_media", "media_control", "make_call", "take_photo", "record_video", "navigate", "lock_screen", "cancel"))
            assertFalse(n, Seguimiento.vale(listOf(Accion("set_timer"), Accion(n))))
    }

    @Test fun `si no salio nada de lo oido, se calla`() = assertFalse(Seguimiento.vale(emptyList()))

    @Test fun `despedirse cierra`() {
        for (t in listOf("gracias", "Nada más, gracias", "ya está", "adiós", "eso es todo", "thanks", "that's all")) assertTrue(t, Seguimiento.despide(t))
        for (t in listOf("gracias a Dios pon una alarma", "nada", "apágalo")) assertFalse(t, Seguimiento.despide(t))
    }
}
