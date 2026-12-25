package com.argalla.ordenes.nucleo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PruebasTest {
    private val puesta = { "1\n" }
    private val sin = { "" }

    @Test fun `sin la llave nadie da ordenes por intent aunque sea la version de depuracion`() {
        assertFalse(Pruebas.porIntent("debug", sin))
        assertFalse(Pruebas.porIntent("debug") { "0" })
    }

    @Test fun `con la llave la version de depuracion acepta ordenes por intent y las demas nunca`() {
        assertTrue(Pruebas.porIntent("debug", puesta))
        assertFalse(Pruebas.porIntent("pruebas", puesta))
        assertFalse(Pruebas.porIntent("release", puesta))
    }

    @Test fun `la difusion de adb pide la llave ademas de ser depurable`() {
        assertFalse(Pruebas.porDifusion(true, sin))
        assertTrue(Pruebas.porDifusion(true, puesta))
        assertFalse(Pruebas.porDifusion(false, puesta))
    }

    @Test fun `el registro viene apagado salvo en la version de pruebas o con la llave`() {
        assertFalse(Pruebas.registroDeFabrica("debug", sin))
        assertFalse(Pruebas.registroDeFabrica("release", sin))
        assertTrue(Pruebas.registroDeFabrica("pruebas", sin))
        assertTrue(Pruebas.registroDeFabrica("debug", puesta))
    }

    @Test fun `la version publicada no llega a mirar la llave`() {
        var mirada = false
        Pruebas.porIntent("release") { mirada = true; "1" }
        Pruebas.porDifusion(false) { mirada = true; "1" }
        assertFalse(mirada)
    }

    @Test fun `los ficheros de la carpeta compartida solo valen donde ninguna otra app llega, o con la llave`() {
        assertTrue(Pruebas.ficherosDeFuera(30, sin))
        assertTrue(Pruebas.ficherosDeFuera(36, sin))
        assertFalse(Pruebas.ficherosDeFuera(29, sin))
        assertFalse(Pruebas.ficherosDeFuera(28, sin))
        assertTrue(Pruebas.ficherosDeFuera(28, puesta))
    }
}
