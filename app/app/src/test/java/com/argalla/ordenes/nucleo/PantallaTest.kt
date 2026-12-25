package com.argalla.ordenes.nucleo

import com.argalla.ordenes.ejecutar.PantallaDeGuion
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PantallaTest {
    private val rejilla = Vista("Instagram", listOf(Elemento(1, "field", "", pista = "Buscar"), Elemento(2, "button", "Foto de alguien")))
    private val conTexto = rejilla.copy(elementos = listOf(Elemento(1, "field", "jimena", pista = "Buscar"), Elemento(2, "button", "Foto de alguien")))
    private val resultados = rejilla.copy(elementos = listOf(Elemento(1, "field", "jimena", pista = "Buscar"), Elemento(2, "button", "jimena.prieto")))

    @Test fun `tras escribir en un buscador espera a los resultados y no a la rejilla de antes`() = runTest {
        val p = PantallaDeGuion(rejilla)
        val antes = p.mira()
        // 23-12: el campo cambia al momento y los resultados llegan un segundo después
        p.vista = conTexto
        p.alMirar = { if (currentTime > 1_000) p.vista = resultados }
        assertEquals(resultados, p.trasPaso(antes, 1_500).vista)
    }

    @Test fun `si el paso no cambia nada no espera para siempre`() = runTest {
        val p = PantallaDeGuion(rejilla)
        p.trasPaso(p.mira(), 1_500)
        assertTrue("tardó $currentTime ms", currentTime in 1_500..3_000)
    }

    @Test fun `una pantalla que aun carga no cuenta como quieta`() = runTest {
        val p = PantallaDeGuion(rejilla)
        p.cargando = true
        p.alMirar = { if (currentTime > 2_000) { p.cargando = false; p.vista = resultados } }
        assertEquals(resultados, p.quieta().vista)
    }

    @Test fun `una rueda que no para no bloquea la tarea`() = runTest {
        val p = PantallaDeGuion(rejilla)
        p.cargando = true
        p.quieta()
        assertTrue("tardó $currentTime ms", currentTime < 6_000)
    }

    @Test fun `la barra del navegador no cuenta como carga si la pagina ya esta`() {
        assertFalse(Foto.carga(navegador = true, hayPagina = true, paginaVacia = false, ruedas = listOf(false)))
    }

    @Test fun `la barra del navegador cuenta mientras no hay pagina`() {
        assertTrue(Foto.carga(navegador = true, hayPagina = false, paginaVacia = false, ruedas = listOf(false)))
        assertFalse(Foto.carga(navegador = true, hayPagina = false, paginaVacia = false, ruedas = emptyList()))
    }

    @Test fun `una rueda de la pagina, una pagina vacia o la rueda de otra app si cuentan`() {
        assertTrue(Foto.carga(navegador = true, hayPagina = true, paginaVacia = false, ruedas = listOf(false, true)))
        assertTrue(Foto.carga(navegador = true, hayPagina = true, paginaVacia = true, ruedas = emptyList()))
        assertTrue(Foto.carga(navegador = false, hayPagina = true, paginaVacia = false, ruedas = listOf(false)))
        assertFalse(Foto.carga(navegador = false, hayPagina = true, paginaVacia = false, ruedas = emptyList()))
    }
}
