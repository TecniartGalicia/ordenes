package com.argalla.ordenes.nucleo

import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.memoria.CofreDePrueba
import com.argalla.ordenes.memoria.PasoGuardado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecorridosTest {
    private val ajustes = Vista("Ajustes", listOf(
        Elemento(1, "field", "", id = "search_src_text", pista = "Buscar en Ajustes"),
        Elemento(2, "button", "Pantalla"),
        Elemento(3, "switch", "Tema oscuro", estado = "off", puesto = false),
        Elemento(0, "text", "Versión de Android"),
    ))

    @Test fun guardaPorRotuloYVuelveAEncontrarloEnOtraPosicion() {
        val g = Recorridos.guarda(ajustes, Paso.Pulsa(2))!!
        assertEquals(PasoGuardado("pulsa", "Ajustes", "button", "Pantalla"), g)
        // la misma pantalla con otro orden: «Pantalla» ahora es el 7
        val otra = Vista("Ajustes", listOf(Elemento(5, "button", "Sonido"), Elemento(7, "button", "Pantalla")))
        assertEquals(Paso.Pulsa(7), Recorridos.paso(g, Recorridos.busca(otra, g)))
    }

    @Test fun losCamposSeBuscanPorPistaOIdentificador() {
        val g = Recorridos.guarda(ajustes, Paso.Escribe(1, "tamaño de letra"))!!
        assertEquals("tamaño de letra", g.texto)
        val otra = Vista("Ajustes", listOf(Elemento(4, "field", "algo escrito", id = "search_src_text", pista = "")))
        assertEquals(Paso.Escribe(4, "tamaño de letra"), Recorridos.paso(g, Recorridos.busca(otra, g)))
    }

    @Test fun interruptorRecuerdaSiEraEncenderOApagar() {
        val g = Recorridos.guarda(ajustes, Paso.Deja(3, true))!!
        assertEquals("enciende", g.que)
        assertEquals(Paso.Deja(3, true), Recorridos.paso(g, Recorridos.busca(ajustes, g)))
    }

    @Test fun otraAppOSinElRotuloNoEncaja() {
        val g = Recorridos.guarda(ajustes, Paso.Pulsa(2))!!
        assertNull(Recorridos.busca(ajustes.copy(app = "Contactos"), g))
        assertNull(Recorridos.busca(Vista("Ajustes", listOf(Elemento(2, "button", "Sonido"))), g))
    }

    @Test fun sinRotuloNiIdentificadorNoSePuedeGuardar() {
        val v = Vista("X", listOf(Elemento(1, "button", "")))
        assertNull(Recorridos.guarda(v, Paso.Pulsa(1)))
    }

    @Test fun seGuardaEnLaMemoriaYSeLeeIgual() {
        val m = Memoria(CofreDePrueba())
        val pasos = listOf(PasoGuardado("abre", texto = "Ajustes"), Recorridos.guarda(ajustes, Paso.Escribe(1, "tema oscuro"))!!, Recorridos.guarda(ajustes, Paso.Deja(3, true))!!)
        m.aprendeRecorrido("Pon el tema oscuro", pasos, "x")
        assertEquals(pasos, m.recorrido("pon el tema oscuro"))
        m.olvidaRecorrido("pon el tema oscuro")
        assertNull(m.recorrido("pon el tema oscuro"))
    }
}

class IdentidadTest {
    @Test fun reconocePeticionesDeHuellaYPin() {
        assertEquals(true, Guardia.pideIdentidad(Vista("BBVA", listOf(Elemento(0, "text", "Toca el sensor de huellas")))))
        assertEquals(true, Guardia.pideIdentidad(Vista("System UI", listOf(Elemento(0, "text", "Verify it's you")))))
        assertEquals(true, Guardia.pideIdentidad(Vista("Banco", listOf(Elemento(1, "field", "", secreto = true, pista = "Clave")))))
        assertEquals(true, Guardia.pideIdentidad(Vista("Banco", listOf(Elemento(0, "text", "Introduce tu PIN")))))
    }

    @Test fun noConfundeLosAjustesDeSeguridad() {
        val ajustes = Vista("Ajustes", listOf(Elemento(1, "button", "Huella digital"), Elemento(2, "button", "Desbloqueo facial"), Elemento(3, "button", "PIN de la tarjeta SIM")))
        assertEquals(false, Guardia.pideIdentidad(ajustes))
    }
}
