package com.argalla.ordenes.memoria

import com.argalla.ordenes.nucleo.Accion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CofreDePrueba : Cofre {
    val guardado = HashMap<String, List<Recuerdo>>()
    override fun lee(perfil: String) = guardado[perfil].orEmpty()
    override fun guarda(perfil: String, todo: List<Recuerdo>) { guardado[perfil] = todo.toList() }
    override fun borra(perfil: String) { guardado.remove(perfil) }
}

class MemoriaTest {
    private val cofre = CofreDePrueba()
    private val m = Memoria(cofre) { 1000L }

    @Test fun palabraPropiaSeGuardaYSeReconoceConArticulos() {
        assertNull(m.palabra(Clase.PERSONA, "mamá"))
        m.aprendePalabra(Clase.PERSONA, "a mamá", "Carmen López\u001F+34600111222", "mamá → Carmen López")
        assertEquals("Carmen López\u001F+34600111222", m.palabra(Clase.PERSONA, "Mamá"))
        assertEquals("Carmen López\u001F+34600111222", m.palabra(Clase.PERSONA, "mi mama"))
        assertNull(m.palabra(Clase.SITIO, "mamá"))
    }

    @Test fun losRecorridosDeAntesDeLaReglaSeRetiranAlCargarYLoDemasSeQueda() {
        val viejo = Recuerdo(1, Clase.RECORRIDO, "crea una nota en markor", "x", "nota en Markor (3 pasos)", 1)
        val sitio = Recuerdo(2, Clase.SITIO, "gimnasio", "Rúa do Río 3", "el gimnasio → Rúa do Río 3", 1)
        cofre.guardado[m.perfil] = listOf(viejo, sitio)
        val otra = Memoria(cofre)
        assertNull(otra.recorrido("crea una nota en Markor"))
        assertEquals(listOf(sitio), cofre.guardado[m.perfil])
        assertEquals("Rúa do Río 3", otra.palabra(Clase.SITIO, "el gimnasio"))
    }

    @Test fun sobrevivenAUnaMemoriaNueva() {
        m.aprendePalabra(Clase.SITIO, "el gimnasio", "Rúa do Río 3, Lugo", "el gimnasio → Rúa do Río 3")
        val otra = Memoria(cofre)
        assertEquals("Rúa do Río 3, Lugo", otra.palabra(Clase.SITIO, "gimnasio"))
    }

    @Test fun correccionExactaYConOtrosNumeros() {
        m.aprendeCorreccion("cronometra cinco minutos", listOf(Accion("set_timer", mapOf("duration" to "cinco minutos"))), "x")
        assertEquals(listOf(Accion("set_timer", mapOf("duration" to "cinco minutos"))), m.correccion("Cronometra cinco minutos"))
        assertEquals(listOf(Accion("set_timer", mapOf("duration" to "diez minutos"))), m.correccion("cronometra diez minutos"))
        assertEquals(listOf(Accion("set_timer", mapOf("duration" to "20 minutos"))), m.correccion("cronometra 20 minutos"))
        assertNull(m.correccion("cronometra la carrera"))
        assertNull(m.correccion("cronometra cinco segundos y para"))
    }

    @Test fun correccionSinNumerosGuardaLosDatosTalCual() {
        m.aprendeCorreccion("métete en el wasap", listOf(Accion("open_app", mapOf("app" to "wasap"))), "x")
        assertEquals(listOf(Accion("open_app", mapOf("app" to "wasap"))), m.correccion("metete en el wasap"))
    }

    @Test fun variasAccionesSeConservan() {
        val a = listOf(Accion("toggle", mapOf("setting" to "do_not_disturb", "state" to "on")), Accion("create_alarm", mapOf("time" to "siete")))
        m.aprendeCorreccion("buenas noches alarma a las siete", a, "x")
        assertEquals(a, m.correccion("buenas noches alarma a las siete"))
    }

    @Test fun preferenciaALaSegundaIgual() {
        m.anotaEleccion("send_message:carmen", "SMS", "x")
        assertNull(m.preferencia("send_message:carmen"))
        m.anotaEleccion("send_message:carmen", "sms", "x")
        assertEquals("sms", m.preferencia("send_message:carmen"))
        m.anotaEleccion("send_message:carmen", "whatsapp", "x")
        assertNull("una elección distinta deshace la preferencia", m.preferencia("send_message:carmen"))
    }

    @Test fun olvidarUnoYTodo() {
        m.aprendePalabra(Clase.PERSONA, "mamá", "Carmen", "a")
        m.aprendePalabra(Clase.SITIO, "casa", "Calle Mayor 1", "b")
        assertEquals(2, m.lista().size)
        m.olvida(m.lista().first { it.clase == Clase.SITIO }.id)
        assertNull(m.palabra(Clase.SITIO, "casa"))
        m.olvidaTodo()
        assertTrue(m.lista().isEmpty())
        assertTrue(cofre.guardado.isEmpty())
    }

    @Test fun cadaPerfilVeLoSuyo() {
        val todas = Memorias(cofre) { 1000L }
        todas.de(Memoria.DUENO).aprendePalabra(Clase.PERSONA, "mamá", "Carmen", "a")
        assertNull(todas.de("otra").palabra(Clase.PERSONA, "mamá"))
        todas.de("otra").aprendePalabra(Clase.PERSONA, "mamá", "Rosa", "b")
        assertEquals("Carmen", todas.de(Memoria.DUENO).palabra(Clase.PERSONA, "mamá"))
        assertEquals("Rosa", todas.de("otra").palabra(Clase.PERSONA, "mamá"))
        // siempre la misma memoria para el mismo perfil
        assertTrue(todas.de("otra") === todas.de("otra"))
    }

    @Test fun laListaNoEnseñaLasEleccionesSueltas() {
        m.anotaEleccion("send_message:carmen", "sms", "x")
        assertTrue(m.lista().isEmpty())
    }

    @Test fun `un fallo apuntado se recupera entero y el mismo dicho lo sustituye`() {
        val f = com.argalla.ordenes.nucleo.Fallo("pon música", listOf(Accion("play_media")), "", emptyList())
        m.apuntaFallo(f)
        assertEquals(listOf(f), m.fallos())
        val g = f.copy(queria = "pon un temporizador de cinco minutos", bien = listOf(Accion("set_timer", mapOf("duration" to "cinco minutos"))))
        m.apuntaFallo(g)
        assertEquals(listOf(g), m.fallos())
    }

    @Test fun `se guardan los doscientos ultimos fallos`() {
        repeat(205) { m.apuntaFallo(com.argalla.ordenes.nucleo.Fallo("orden $it", emptyList(), "", emptyList())) }
        assertEquals(200, m.fallos().size)
        assertEquals("orden 204", m.fallos().last().dicho)
        assertEquals("orden 5", m.fallos().first().dicho)
    }

    @Test fun `un fallo con caracteres de control en la frase no se pierde`() {
        m.apuntaFallo(com.argalla.ordenes.nucleo.Fallo("pon\u001C música", emptyList(), "", emptyList()))
        assertEquals("pon  música", m.fallos().single().dicho)
    }
}
