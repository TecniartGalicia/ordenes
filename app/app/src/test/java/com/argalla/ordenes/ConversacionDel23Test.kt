package com.argalla.ordenes

import com.argalla.ordenes.ejecutar.Contacto
import com.argalla.ordenes.ejecutar.Resultado
import com.argalla.ordenes.memoria.CofreDePrueba
import com.argalla.ordenes.memoria.Memorias
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Delante
import com.argalla.ordenes.nucleo.Reflejo
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * El examen de conversación (plan de conversación, F): las secuencias que fallaron en el S25 el 23-12, con lo que de verdad contestó el
 * modelo pequeño (sacado del registro) y el Reflejo de verdad. El reformulador es de guion: lo que se comprueba es el camino, no el
 * modelo grande.
 */
class ConversacionDel23Test {
    private val e = EntornoDePrueba().apply { conReflejo = Reflejo.lee(File("src/main/assets/reflejo.json").readText()) }
    private val memorias = Memorias(CofreDePrueba()) { 1000L }
    private val duenno = Quien("dueno", conocida = true)
    private fun TestScope.conversacion() = Conversacion(e, memorias::de, this, object : Oyente {})
    private fun hechas() = e.hechas.map { it.accion.nombre }

    @Test fun `apagalo tras el temporizador no bloquea la pantalla`() = runTest {
        e.modelo["cronometra 10 minutos"] = listOf(Accion("set_timer", mapOf("duration" to "10 minutos")))
        e.modelo["apágalo"] = listOf(Accion("lock_screen"))
        e.modelo["cancela el temporizador de 10 minutos"] = listOf(Accion("cancel"))
        e.resultado = { if (it.accion.nombre == "set_timer") Resultado.Hecho("Temporizador de 10 minutos.") else Resultado.Hecho("hecho") }
        e.reformulador = { if (it == "apágalo") "cancela el temporizador de 10 minutos" else null }
        val c = conversacion()
        c.recibe("cronometra 10 minutos", duenno); advanceUntilIdle()
        c.recibe("apágalo", duenno); advanceUntilIdle()
        assertEquals(listOf("set_timer", "screen_task"), hechas())
        assertEquals("cancela el temporizador de 10 minutos", e.hechas.last().orden)
    }

    @Test fun `apagalo sin modelo grande tampoco bloquea la pantalla`() = runTest {
        e.modelo["cronometra 10 minutos"] = listOf(Accion("set_timer", mapOf("duration" to "10 minutos")))
        e.modelo["apágalo"] = listOf(Accion("lock_screen"))
        val c = conversacion()
        c.recibe("cronometra 10 minutos", duenno); advanceUntilIdle()
        c.recibe("apágalo", duenno); advanceUntilIdle()
        assertEquals(listOf("set_timer", "screen_task"), hechas())
        // el agente sabe de qué se hablaba
        assertTrue(e.hechas.last().hilo.contains("cronometra 10 minutos"))
    }

    @Test fun `abrelas tras leer los avisos no va a la lista de la compra`() = runTest {
        e.modelo["revisa mis notificaciones de Instagram"] = listOf(Accion("read_messages", mapOf("app" to "Instagram")))
        e.modelo["ábrelas"] = listOf(Accion("add_to_list", mapOf("item" to "las")))
        e.modelo["abre las notificaciones de Instagram"] = listOf(Accion("open_app", mapOf("app" to "Instagram")))
        e.resultado = { if (it.accion.nombre == "read_messages") Resultado.Hecho("Instagram, Vilas: Te ha enviado un reel") else Resultado.Hecho("hecho") }
        e.reformulador = { if (it == "ábrelas") "abre las notificaciones de Instagram" else null }
        val c = conversacion()
        c.recibe("revisa mis notificaciones de Instagram", duenno); advanceUntilIdle()
        c.recibe("ábrelas", duenno); advanceUntilIdle()
        assertTrue(hechas().toString(), "add_to_list" !in hechas())
        assertEquals("read_messages", hechas().first())
    }

    @Test fun `elimina el temporizador no abre la camara`() = runTest {
        e.modelo["elimina el temporizador"] = listOf(Accion("take_photo"))
        e.modelo["cancela el temporizador"] = listOf(Accion("cancel"))
        val c = conversacion()
        c.recibe("elimina el temporizador", duenno); advanceUntilIdle()
        c.recibe("cancela el temporizador", duenno); advanceUntilIdle()
        assertEquals(listOf("screen_task", "screen_task"), hechas())
    }

    @Test fun `apaga el internet y la version de android sin agente ni busqueda`() = runTest {
        e.modelo["apaga el Internet"] = listOf(Accion("web_search"))
        e.modelo["qué versión de Android tengo"] = listOf(Accion("web_search"))
        val c = conversacion()
        c.recibe("apaga el Internet", duenno); advanceUntilIdle()
        c.recibe("qué versión de Android tengo", duenno); advanceUntilIdle()
        assertEquals(listOf(Accion("toggle", mapOf("setting" to "mobile_data", "state" to "off")), Accion("phone_info", mapOf("what" to "android"))), e.hechas.map { it.accion })
    }

    @Test fun `un SMS a Jimena acaba en Jime y solo se envia tras el si`() = runTest {
        e.modelo["manda un SMS"] = listOf(Accion("send_message", mapOf("app" to "SMS")))
        val jime = Contacto("Jime", "678 000 000")
        e.contactos = listOf(Contacto("Marina (Jimena)", "600 000 001"), Contacto("Jimena Gim24", "600 000 002"), Contacto("Jimena Castro", "600 000 003"), jime)
        val c = conversacion()
        c.recibe("manda un SMS", duenno); advanceUntilIdle()
        c.recibe("a Jimena", duenno); advanceUntilIdle()
        c.recibe("hola", duenno); advanceUntilIdle()
        // antes de confirmar nada, cuál de ellas
        assertTrue(c.pendiente is Pendiente.Elegir)
        c.recibe("el contacto es Jime", duenno); advanceUntilIdle()
        val p = c.pendiente as Pendiente.Confirmar
        assertTrue(p.pregunta, p.pregunta.contains("Jime") && p.pregunta.contains("hola"))
        assertTrue(hechas().isEmpty())
        c.recibe("sí", duenno); advanceUntilIdle()
        assertEquals("678 000 000", e.hechas.single().accion["to"])
    }

    @Test fun `en el banco lo reformulado no se apunta`() = runTest {
        e.enfrente = Delante("Santander", "es.bancosantander.apps", inicio = false, nuestra = false, reservada = true)
        e.modelo["puedes ver mis cuentas"] = listOf(Accion("screen_task"))
        e.resultado = { Resultado.Hecho("Dos cuentas", reservado = true) }
        e.reformulador = { if (it == "abre la que acaban 12 34") "abre la cuenta de Santander que acaba en 12 34" else null }
        e.modelo["abre la cuenta de Santander que acaba en 12 34"] = listOf(Accion("screen_task"))
        val c = conversacion()
        c.recibe("puedes ver mis cuentas", duenno, enBurbuja = true); advanceUntilIdle()
        c.recibe("abre la que acaban 12 34", duenno, enBurbuja = true); advanceUntilIdle()
        val r = e.apuntes.single { it.first == "REFORMULA" }
        assertTrue("se apuntó sin marcar como reservado", r.third)
        assertTrue(e.hechas.last().reservado)
    }
}
