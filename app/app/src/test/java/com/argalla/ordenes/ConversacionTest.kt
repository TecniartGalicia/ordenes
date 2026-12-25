package com.argalla.ordenes

import com.argalla.ordenes.ejecutar.A_QUIEN
import com.argalla.ordenes.ejecutar.Contacto
import com.argalla.ordenes.ejecutar.Resultado
import com.argalla.ordenes.memoria.CofreDePrueba
import com.argalla.ordenes.memoria.Memorias
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Delante
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Un entorno de guion: lo que «entiende» el modelo para cada orden, qué hay delante y qué se ha hecho. */
class EntornoDePrueba : Entorno {
    val modelo = HashMap<String, List<Accion>>()
    var entendidas = 0
    val hechas = ArrayList<Encargo>()
    var resultado: (Encargo) -> Resultado = { Resultado.Hecho("hecho ${it.accion.nombre}") }
    var contactos: List<Contacto> = emptyList()
    var enfrente: Delante? = Delante("Inicio", "es.inicio", inicio = true, nuestra = false, reservada = false)
    var tocaria: String? = null
    var responder: Respondible? = Respondible(false)
    val apuntes = ArrayList<Triple<String, String, Boolean>>()
    var reloj = 1_000_000L
    var conReflejo: com.argalla.ordenes.nucleo.Reflejo? = null
    /** El reformulador de guion: lo que devolvería el modelo grande para cada frase (null: no hay modelo grande). */
    var reformulador: (String) -> String? = { null }
    val reformulados = ArrayList<Pair<String, String>>()
    val pedidas = ArrayList<String>()

    override suspend fun entiende(orden: String): Pair<List<Accion>, Long> { entendidas++; pedidas += orden; return (modelo[orden] ?: emptyList()) to 50L }
    override suspend fun reformula(hilo: String, dicho: String): String? { reformulados += hilo to dicho; return reformulador(dicho) }
    override suspend fun hace(e: Encargo): Resultado { hechas += e; return resultado(e) }
    override fun buscaContactos(texto: String) = contactos.filter { texto.lowercase() in it.nombre.lowercase() }
    override fun delante() = enfrente
    override fun queTocaria(objetivo: String) = tocaria
    override fun esTelefonoDelante() = false
    override fun paraResponder() = responder
    override fun hayBusquedaEn(app: String) = false
    override fun hayHallazgosEn(app: String) = false
    override fun textoHallado(cual: Int): String? = null
    override fun texto(id: Int, vararg a: Any) = "#$id" + a.joinToString("|", "(", ")")
    override fun apunta(tipo: String, texto: String, reservado: Boolean) { apuntes += Triple(tipo, texto, reservado) }
    override fun ahora() = reloj
    override fun hoy(): LocalDateTime = LocalDateTime.of(2026, 12, 18, 10, 0)
    override fun reflejo() = conReflejo
}

class ConversacionTest {
    private val e = EntornoDePrueba()
    private val memorias = Memorias(CofreDePrueba()) { 1000L }
    private val duenno = Quien("dueno", conocida = true)
    private val extranna = Quien("_nadie", conocida = false)

    private fun TestScope.conversacion() = Conversacion(e, memorias::de, this, object : Oyente {})
    private fun hechas() = e.hechas.map { it.accion.nombre }

    private val reflejoDePrueba = com.argalla.ordenes.nucleo.Reflejo(
        mapOf("create_alarm" to setOf("pon", "alarma"), "reply" to setOf("responde", "contesta")), setOf("el", "la", "una", "a", "las", "de", "en"),
    )

    @Test fun `con agente un saludo lo decide el agente con la frase entera`() = runTest {
        e.conReflejo = reflejoDePrueba
        e.modelo["hola"] = listOf(Accion("chat"))
        val c = conversacion()
        c.recibe("hola", duenno); advanceUntilIdle()
        assertEquals(listOf("screen_task"), hechas())
        assertEquals("hola", e.hechas.single().orden)
        assertTrue(e.apuntes.any { it.first == "REFLEJO" })
    }

    @Test fun `con agente una orden clara se queda en el modelo pequeño`() = runTest {
        e.conReflejo = reflejoDePrueba
        e.modelo["pon una alarma a las siete"] = listOf(Accion("create_alarm", mapOf("time" to "a las siete")))
        val c = conversacion()
        c.recibe("pon una alarma a las siete", duenno); advanceUntilIdle()
        assertEquals(listOf("create_alarm"), hechas())
    }

    @Test fun `con agente lo que el modelo pequeño encaja a la fuerza va al agente sin pedir confirmacion de su error`() = runTest {
        e.conReflejo = reflejoDePrueba
        // visto en el examen: una pregunta sobre una nota tomada por «responder un mensaje»
        e.modelo["Is the note titled To-Do in Joplin a todo? Respond with True or False"] = listOf(Accion("reply", mapOf("text" to "True")))
        val c = conversacion()
        c.recibe("Is the note titled To-Do in Joplin a todo? Respond with True or False", duenno); advanceUntilIdle()
        assertNull(c.pendiente)
        assertEquals(listOf("screen_task"), hechas())
    }

    @Test fun `sin agente todo sigue en el modelo pequeño`() = runTest {
        e.modelo["pon una alarma y dime algo"] = listOf(Accion("create_alarm", mapOf("time" to "siete")))
        e.modelo["hola"] = listOf(Accion("chat"))
        val c = conversacion()
        c.recibe("hola", duenno); advanceUntilIdle()
        assertEquals(listOf("chat"), hechas())
    }

    @Test fun `un mensaje se ensenna y solo se envia con el si del duenno`() = runTest {
        e.modelo["manda a Lucía que llego tarde"] = listOf(Accion("send_message", mapOf("to" to "Lucía", "text" to "llego tarde")))
        val c = conversacion()
        c.recibe("manda a Lucía que llego tarde", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Confirmar)
        assertTrue(hechas().isEmpty())
        // el «sí» de una voz que no se reconoce no vale
        c.recibe("sí", extranna); advanceUntilIdle()
        assertTrue(hechas().isEmpty())
        assertTrue(c.pendiente is Pendiente.Confirmar)
        c.recibe("sí", duenno); advanceUntilIdle()
        assertEquals(listOf("send_message"), hechas())
    }

    @Test fun `una pregunta sin contestar caduca y un vale suelto no envia nada`() = runTest {
        e.modelo["llama a mamá"] = listOf(Accion("make_call", mapOf("contact" to "mamá")))
        val c = conversacion()
        c.recibe("llama a mamá", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Confirmar)
        e.reloj += 130_000
        c.recibe("vale", duenno); advanceUntilIdle()
        assertTrue(hechas().none { it == "make_call" })
        assertNull(c.pendiente)
    }

    @Test fun `pregunta el dato que falta y sigue con la respuesta`() = runTest {
        e.modelo["pon un temporizador"] = listOf(Accion("set_timer"))
        val c = conversacion()
        c.recibe("pon un temporizador", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Dato)
        c.recibe("cinco minutos", duenno); advanceUntilIdle()
        assertEquals(listOf(Accion("set_timer", mapOf("duration" to "cinco minutos"))), e.hechas.map { it.accion })
    }

    @Test fun `aprende una correccion y la siguiente vez no pregunta al modelo`() = runTest {
        e.modelo["cronometra cinco minutos"] = listOf(Accion("create_event", mapOf("title" to "cronometra", "when" to "cinco minutos")))
        e.modelo["pon un temporizador de cinco minutos"] = listOf(Accion("set_timer", mapOf("duration" to "cinco minutos")))
        val c = conversacion()
        c.recibe("cronometra cinco minutos", duenno); advanceUntilIdle()
        c.recibe("no, quería decir pon un temporizador de cinco minutos", duenno); advanceUntilIdle()
        assertEquals(listOf("create_event", "set_timer"), hechas())
        val antes = e.entendidas
        c.recibe("cronometra cinco minutos", duenno); advanceUntilIdle()
        assertEquals(antes, e.entendidas)
        // con sus datos: el Comprobador no se los quita aunque no estén en la orden mal dicha
        assertEquals(Accion("set_timer", mapOf("duration" to "cinco minutos")), e.hechas.last().accion)
    }

    @Test fun `una voz desconocida no elige el contacto de lo que pidio el duenno`() = runTest {
        e.modelo["llama a Ana"] = listOf(Accion("make_call", mapOf("contact" to "Ana")))
        e.resultado = { if ("contact" in it.accion.datos && it.accion["contact"] == "Ana") Resultado.Elige("¿Cuál?", listOf(Contacto("Ana López", "600"), Contacto("Ana Ruiz", "700"))) else Resultado.Hecho("llamando") }
        val c = conversacion()
        c.recibe("llama a Ana", duenno); advanceUntilIdle()
        c.confirma(); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Elegir)
        c.recibe("Ana Ruiz", extranna); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Elegir)
        c.recibe("Ana Ruiz", duenno); advanceUntilIdle()
        assertEquals("700", e.hechas.last().accion["contact"])
    }

    @Test fun `responde a quien se ensenno al confirmar, y eso no va al registro`() = runTest {
        e.modelo["contéstale que sí"] = listOf(Accion("reply", mapOf("text" to "sí")))
        e.responder = Respondible(true, "clave-de-laura", "Laura")
        val c = conversacion()
        c.recibe("contéstale que sí", duenno); advanceUntilIdle()
        assertTrue((c.pendiente as Pendiente.Confirmar).pregunta.contains("Laura"))
        // llega otro mensaje antes del «sí»: da igual, se responde al que se enseñó
        e.responder = Respondible(true, "clave-de-otro", "Otro")
        c.confirma(); advanceUntilIdle()
        assertEquals("clave-de-laura", e.hechas.single().accion[A_QUIEN])
        assertTrue(e.apuntes.none { "clave-de-laura" in it.second })
    }

    @Test fun `sin permiso de avisos, responder no se confirma y quien lo haga pedira el permiso`() = runTest {
        e.modelo["contéstale que sí"] = listOf(Accion("reply", mapOf("text" to "sí")))
        e.responder = null
        val c = conversacion()
        c.recibe("contéstale que sí", duenno); advanceUntilIdle()
        assertNull(c.pendiente)
        assertEquals(listOf("reply"), hechas())
        assertNull(e.hechas.single().accion[A_QUIEN])
    }

    @Test fun `en una app reservada nada de lo leido va al registro, tampoco al contestar desde la app`() = runTest {
        e.enfrente = Delante("Banco", "es.banco", inicio = false, nuestra = false, reservada = true)
        e.tocaria = "Transferir 1.500 € a Juan Pérez"
        e.modelo["pulsa transferir"] = listOf(Accion("press", mapOf("target" to "transferir")))
        // lo que se contesta trae texto leído del banco: tiene que seguir tapado aunque el «sí» se diga ya fuera de la burbuja
        e.resultado = { Resultado.Hecho("He pulsado «Transferir 1.500 € a Juan Pérez»") }
        val c = conversacion()
        c.recibe("pulsa transferir", duenno, enBurbuja = true); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Confirmar)
        // el «sí» se dice ya en nuestra app, sin la burbuja
        c.recibe("sí", duenno); advanceUntilIdle()
        assertEquals(listOf("press"), hechas())
        val fugas = e.apuntes.filter { !it.third && ("1.500" in it.second || "Juan" in it.second) }
        assertTrue(fugas.toString(), fugas.isEmpty())
    }

    @Test fun `pulsar sin saber que se tocaria se pregunta con lo dicho`() = runTest {
        e.enfrente = Delante("Tienda", "es.tienda", inicio = false, nuestra = false, reservada = false)
        e.tocaria = null
        e.modelo["pulsa pagar"] = listOf(Accion("press", mapOf("target" to "pagar")))
        val c = conversacion()
        c.recibe("pulsa pagar", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Confirmar)
        assertTrue(hechas().isEmpty())
    }

    @Test fun `lo pendiente lo contesta quien lo pidio y se hace con su memoria`() = runTest {
        memorias.de("dueno").aprendePalabra(com.argalla.ordenes.memoria.Clase.PERSONA, "mamá", "Lucía Prieto\u001F600", "x")
        e.modelo["llama a mamá"] = listOf(Accion("make_call", mapOf("contact" to "mamá")))
        val c = conversacion()
        c.recibe("llama a mamá", duenno); advanceUntilIdle()
        assertTrue((c.pendiente as Pendiente.Confirmar).pregunta.contains("Lucía Prieto"))
        // otra voz conocida no lo confirma
        c.recibe("sí", Quien("p2", conocida = true)); advanceUntilIdle()
        assertTrue(hechas().isEmpty())
        // el botón sí, y con la memoria del dueño
        c.confirma(); advanceUntilIdle()
        assertEquals(listOf("make_call"), hechas())
        assertEquals("dueno", c.memoria.perfil)
    }

    @Test fun `una voz desconocida no puede ensennar una correccion`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["pon un temporizador de cinco minutos"] = listOf(Accion("set_timer", mapOf("duration" to "cinco minutos")))
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.recibe("no, quería decir pon un temporizador de cinco minutos", extranna); advanceUntilIdle()
        c.recibe("pon un temporizador de cinco minutos", duenno); advanceUntilIdle()
        assertNull(memorias.de("dueno").correccion("pon música"))
    }

    @Test fun `elegir un contacto no vale sobre una confirmacion`() = runTest {
        e.modelo["llama a mamá"] = listOf(Accion("make_call", mapOf("contact" to "mamá")))
        val c = conversacion()
        c.recibe("llama a mamá", duenno); advanceUntilIdle()
        c.elige(Contacto("Otro", "999")); advanceUntilIdle()
        assertTrue(hechas().isEmpty())
        assertTrue(c.pendiente is Pendiente.Confirmar)
    }

    @Test fun `tambien cuando la accion de la rutina pasa por una confirmacion`() = runTest {
        memorias.de("dueno").guardaRutina("buenas noches", listOf(Accion("send_message", mapOf("to" to "Laura", "text" to "buenas noches", "app" to "Telegram"))), "x")
        val c = conversacion()
        c.recibe("buenas noches", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Confirmar)
        c.confirma(); advanceUntilIdle()
        assertTrue(e.hechas.single().orden, "Telegram" in e.hechas.single().orden)
    }

    @Test fun `el no de otra persona cancela tambien el resto de esa orden`() = runTest {
        e.modelo["llama a Ana y abre el correo"] = listOf(Accion("make_call", mapOf("contact" to "Ana")), Accion("open_app", mapOf("app" to "correo")))
        val c = conversacion()
        c.recibe("llama a Ana y abre el correo", duenno); advanceUntilIdle()
        c.recibe("no", extranna); advanceUntilIdle()
        assertTrue(hechas().isEmpty())
    }

    @Test fun `el duenno puede contestar lo que pidio otra voz dada de alta`() = runTest {
        e.modelo["llama a Ana"] = listOf(Accion("make_call", mapOf("contact" to "Ana")))
        val c = conversacion()
        c.recibe("llama a Ana", Quien("p2", conocida = true)); advanceUntilIdle()
        c.recibe("sí", duenno); advanceUntilIdle()
        assertEquals(listOf("make_call"), hechas())
        // con la memoria de quien lo pidió
        assertEquals("p2", c.memoria.perfil)
    }

    @Test fun `un saludo se contesta y no se busca ni se crea nada`() = runTest {
        e.modelo["hola"] = listOf(Accion("web_search", mapOf("query" to "hola")))
        e.modelo["a ver"] = listOf(Accion("create_event"))
        val c = conversacion()
        c.recibe("hola", duenno); advanceUntilIdle()
        c.recibe("a ver", duenno); advanceUntilIdle()
        assertEquals(listOf("chat", "chat"), hechas())
        assertNull(c.pendiente)
    }

    @Test fun `si en la pantalla no esta, se busca en internet`() = runTest {
        e.enfrente = Delante("Google", "com.google.android.googlequicksearchbox", inicio = false, nuestra = false, reservada = false)
        e.modelo["busca lo último de El País"] = listOf(Accion("web_search"))
        e.resultado = { if (it.accion.nombre == "find_on_screen") Resultado.Hecho("no está", vacio = true) else Resultado.Hecho("Buscando") }
        val c = conversacion()
        c.recibe("busca lo último de El País", duenno, enBurbuja = true); advanceUntilIdle()
        assertEquals(listOf("find_on_screen", "web_search"), hechas())
        assertEquals("lo último de El País", e.hechas.last().accion["query"])
    }

    @Test fun `el agente recibe la accion de una rutina, no su nombre`() = runTest {
        memorias.de("dueno").guardaRutina("buenas noches", listOf(Accion("toggle", mapOf("setting" to "wifi", "state" to "off"))), "x")
        val c = conversacion()
        c.recibe("buenas noches", duenno); advanceUntilIdle()
        assertEquals(listOf("toggle"), hechas())
        assertTrue(e.hechas.single().orden, "wifi" in e.hechas.single().orden)
    }

    @Test fun `si se cancela una parte, la correccion no se aprende a medias`() = runTest {
        e.modelo["buenas noches"] = listOf(Accion("open_app", mapOf("app" to "noches")))
        e.modelo["apaga la luz y llama a mamá"] = listOf(Accion("toggle", mapOf("setting" to "flashlight", "state" to "off")), Accion("make_call", mapOf("contact" to "mamá")))
        val c = conversacion()
        c.recibe("buenas noches", duenno); advanceUntilIdle()
        c.recibe("no, quería decir apaga la luz y llama a mamá", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Confirmar)
        c.recibe("no", duenno); advanceUntilIdle()
        assertNull(memorias.de("dueno").correccion("buenas noches"))
    }

    @Test fun `una voz desconocida solo hace lo inofensivo y no deja nada en la memoria del duenno`() = runTest {
        e.modelo["pon una alarma a las siete"] = listOf(Accion("create_alarm", mapOf("time" to "las siete")))
        e.modelo["abre whatsapp"] = listOf(Accion("open_app", mapOf("app" to "whatsapp")))
        val c = conversacion()
        c.recibe("abre whatsapp", extranna); advanceUntilIdle()
        assertTrue(hechas().isEmpty())
        c.recibe("pon una alarma a las siete", extranna); advanceUntilIdle()
        assertEquals(listOf("create_alarm"), hechas())
        assertTrue(memorias.de("dueno").historial().isEmpty())
        assertTrue(memorias.de("_nadie").historial().isEmpty())
        assertFalse(c.puedeCorregir)
    }

    // ---------- el hilo (plan de conversación, A1-A4) ----------

    private fun TestScope.conTemporizador(): Conversacion {
        e.modelo["pon un temporizador de 10 minutos"] = listOf(Accion("set_timer", mapOf("duration" to "10 minutos")))
        e.resultado = { if (it.accion.nombre == "set_timer") Resultado.Hecho("Temporizador de 10 minutos.") else Resultado.Hecho("hecho ${it.accion.nombre}") }
        e.reformulador = { if (it == "apágalo") "cancela el temporizador de 10 minutos" else null }
        val c = conversacion()
        c.recibe("pon un temporizador de 10 minutos", duenno); advanceUntilIdle()
        return c
    }

    @Test fun `una continuacion se reformula con lo hablado antes`() = runTest {
        val c = conTemporizador()
        e.modelo["cancela el temporizador de 10 minutos"] = listOf(Accion("cancel"))
        c.recibe("apágalo", duenno); advanceUntilIdle()
        val (hilo, dicho) = e.reformulados.single()
        assertEquals("apágalo", dicho)
        assertTrue(hilo, hilo.contains("owner: pon un temporizador de 10 minutos"))
        assertTrue(hilo, hilo.contains("assistant: Temporizador de 10 minutos."))
        assertFalse(hilo, hilo.contains("apágalo"))
        assertEquals("cancela el temporizador de 10 minutos", e.pedidas.last())
        assertEquals(listOf("set_timer", "cancel"), hechas())
        assertTrue(e.apuntes.any { it.first == "REFORMULA" && it.second.contains("cancela el temporizador") })
    }

    @Test fun `una orden que se entiende sola no se reformula`() = runTest {
        val c = conTemporizador()
        e.modelo["añade leche a la lista"] = listOf(Accion("add_to_list", mapOf("item" to "leche")))
        c.recibe("añade leche a la lista", duenno); advanceUntilIdle()
        assertTrue(e.reformulados.isEmpty())
        assertEquals("add_to_list", hechas().last())
    }

    @Test fun `una voz desconocida no usa el hilo`() = runTest {
        val c = conTemporizador()
        c.recibe("apágalo", extranna); advanceUntilIdle()
        assertTrue(e.reformulados.isEmpty())
        assertEquals("apágalo", e.pedidas.last())
    }

    @Test fun `sin modelo grande la continuacion sigue tal cual`() = runTest {
        val c = conTemporizador()
        e.reformulador = { null }
        c.recibe("apágalo", duenno); advanceUntilIdle()
        assertEquals(1, e.reformulados.size)
        assertEquals("apágalo", e.pedidas.last())
    }

    @Test fun `olvidar el hilo deja de reformular`() = runTest {
        val c = conTemporizador()
        c.olvidaHilo()
        c.recibe("apágalo", duenno); advanceUntilIdle()
        assertTrue(e.reformulados.isEmpty())
    }

    @Test fun `el agente recibe el hilo`() = runTest {
        e.conReflejo = reflejoDePrueba
        e.modelo["pon una alarma a las siete"] = listOf(Accion("create_alarm", mapOf("time" to "a las siete")))
        e.modelo["hola"] = listOf(Accion("chat"))
        val c = conversacion()
        c.recibe("pon una alarma a las siete", duenno); advanceUntilIdle()
        c.recibe("hola", duenno); advanceUntilIdle()
        val h = e.hechas.last().hilo
        assertEquals("screen_task", e.hechas.last().accion.nombre)
        assertTrue(h, h.contains("owner: pon una alarma a las siete"))
        assertFalse(h, h.contains("owner: hola"))
    }

    // ---------- contactos (plan de conversación, C4 y A5) ----------

    @Test fun `la respuesta a quien pierde la preposicion`() = runTest {
        e.modelo["manda un SMS"] = listOf(Accion("send_message", mapOf("app" to "SMS")))
        val c = conversacion()
        c.recibe("manda un SMS", duenno); advanceUntilIdle()
        c.recibe("a Jimena", duenno); advanceUntilIdle()
        c.recibe("hola", duenno); advanceUntilIdle()
        val p = c.pendiente as Pendiente.Confirmar
        assertEquals("Jimena", p.accion["to"])
    }

    private val jimenas = listOf(Contacto("Jimena Gim24", "600 000 001"), Contacto("Jimena Castro", "600 000 002"))

    @Test fun `con varios contactos se elige antes de confirmar y se confirma con el elegido`() = runTest {
        e.contactos = jimenas
        e.modelo["manda a Jimena que llego tarde"] = listOf(Accion("send_message", mapOf("to" to "Jimena", "text" to "llego tarde")))
        val c = conversacion()
        c.recibe("manda a Jimena que llego tarde", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Elegir)
        c.elige(jimenas[1]); advanceUntilIdle()
        val p = c.pendiente as Pendiente.Confirmar
        assertTrue(p.pregunta, p.pregunta.contains("Jimena Castro"))
        assertTrue(hechas().isEmpty())
        c.confirma(); advanceUntilIdle()
        assertEquals("600 000 002", e.hechas.single().accion["to"])
    }

    @Test fun `el contacto es Jime elige aunque no estuviera en la lista`() = runTest {
        e.contactos = jimenas
        e.modelo["manda a Jimena que llego tarde"] = listOf(Accion("send_message", mapOf("to" to "Jimena", "text" to "llego tarde")))
        val c = conversacion()
        c.recibe("manda a Jimena que llego tarde", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Elegir)
        e.contactos = jimenas + Contacto("Jime", "678 000 000")
        c.recibe("el contacto es Jime", duenno); advanceUntilIdle()
        val p = c.pendiente as Pendiente.Confirmar
        assertTrue(p.pregunta, p.pregunta.contains("Jime"))
        c.recibe("sí", duenno); advanceUntilIdle()
        assertEquals("678 000 000", e.hechas.single().accion["to"])
    }

    @Test fun `el apodo no se aprende si al final se dice que no`() = runTest {
        e.contactos = jimenas
        e.modelo["manda a Jimena que llego tarde"] = listOf(Accion("send_message", mapOf("to" to "Jimena", "text" to "llego tarde")))
        val c = conversacion()
        c.recibe("manda a Jimena que llego tarde", duenno); advanceUntilIdle()
        c.elige(jimenas[1]); advanceUntilIdle()
        c.recibe("no", duenno); advanceUntilIdle()
        assertNull(memorias.de("dueno").palabra(com.argalla.ordenes.memoria.Clase.PERSONA, "Jimena"))
        c.recibe("manda a Jimena que llego tarde", duenno); advanceUntilIdle()
        c.elige(jimenas[1]); advanceUntilIdle()
        c.recibe("sí", duenno); advanceUntilIdle()
        assertTrue(memorias.de("dueno").palabra(com.argalla.ordenes.memoria.Clase.PERSONA, "Jimena")!!.startsWith("Jimena Castro"))
    }

    @Test fun `tras una orden hecha se puede seguir hablando, y tras una fallida no`() = runTest {
        e.modelo["pon un temporizador de 5 minutos"] = listOf(Accion("set_timer", mapOf("duration" to "5 minutos")))
        e.modelo["abre la app rara"] = listOf(Accion("open_app", mapOf("app" to "rara")))
        val c = conversacion()
        c.recibe("pon un temporizador de 5 minutos", duenno); advanceUntilIdle()
        assertTrue(c.puedeSeguir)
        // tras buscar en la pantalla es cuando se dice «ábrelo»
        e.modelo["busca a Lucía"] = listOf(Accion("find_on_screen"))
        e.enfrente = Delante("Contactos", "es.contactos", inicio = false, nuestra = false, reservada = false)
        c.recibe("busca a Lucía", duenno, enBurbuja = true); advanceUntilIdle()
        assertEquals("find_on_screen", hechas().last())
        assertTrue(c.puedeSeguir)
        e.resultado = { Resultado.Error("no está") }
        c.recibe("abre la app rara", duenno); advanceUntilIdle()
        assertFalse(c.puedeSeguir)
    }

    // ---------- atajos (plan de conversación, B2) ----------

    @Test fun `apaga el internet es un interruptor y no una busqueda`() = runTest {
        e.conReflejo = reflejoDePrueba
        e.modelo["apaga el Internet"] = listOf(Accion("web_search"))
        val c = conversacion()
        c.recibe("apaga el Internet", duenno); advanceUntilIdle()
        assertEquals(listOf(Accion("toggle", mapOf("setting" to "mobile_data", "state" to "off"))), e.hechas.map { it.accion })
        assertTrue(e.apuntes.any { it.first == "ATAJO" })
    }

    @Test fun `la version de android se contesta sin el agente`() = runTest {
        e.conReflejo = reflejoDePrueba
        e.modelo["qué versión de Android tengo"] = listOf(Accion("web_search"))
        val c = conversacion()
        c.recibe("qué versión de Android tengo", duenno); advanceUntilIdle()
        assertEquals(listOf("phone_info"), hechas())
    }

    // ---------- arreglos de la revisión final ----------

    @Test fun `con el banco en el hilo lo reformulado no se apunta ni se guarda`() = runTest {
        e.enfrente = Delante("Santander", "es.bancosantander.apps", inicio = false, nuestra = false, reservada = true)
        e.modelo["qué saldo tengo"] = listOf(Accion("screen_task"))
        e.modelo["manda a mamá que tengo 3.240,15 € de saldo"] = listOf(Accion("send_message", mapOf("to" to "mamá", "text" to "que tengo 3.240,15 € de saldo")))
        e.resultado = { if (it.accion.nombre == "screen_task") Resultado.Hecho("3.240,15 €", reservado = true) else Resultado.Hecho("Enviado") }
        e.reformulador = { if (it == "mándaselo a mamá") "manda a mamá que tengo 3.240,15 € de saldo" else null }
        val c = conversacion()
        c.recibe("qué saldo tengo", duenno, enBurbuja = true); advanceUntilIdle()
        // ya en la pantalla de inicio
        e.enfrente = Delante("Inicio", "es.inicio", inicio = true, nuestra = false, reservada = false)
        c.recibe("mándaselo a mamá", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Confirmar)
        c.recibe("sí", duenno); advanceUntilIdle()
        val sueltos = e.apuntes.filter { it.second.contains("3.240") && !it.third }
        assertTrue("apuntado sin marcar: $sueltos", sueltos.isEmpty())
        assertTrue(memorias.de("dueno").historial().none { h -> h.texto.contains("3.240") || h.accion.datos.values.any { it.contains("3.240") } })
    }

    @Test fun `una voz desconocida no ve la agenda`() = runTest {
        e.contactos = jimenas
        e.modelo["llama a Jimena"] = listOf(Accion("make_call", mapOf("contact" to "Jimena")))
        val c = conversacion()
        c.recibe("llama a Jimena", extranna); advanceUntilIdle()
        assertNull(c.pendiente)
        assertTrue(e.apuntes.none { it.second.contains("Gim24") })
        assertTrue(c.lineas.none { it.texto.contains("Gim24") })
    }

    @Test fun `un unico contacto parecido se confirma con su nombre de verdad`() = runTest {
        e.contactos = listOf(Contacto("Juan Pérez", "611 111 111"))
        e.modelo["manda a Juan que te quiero"] = listOf(Accion("send_message", mapOf("to" to "Juan", "text" to "te quiero")))
        val c = conversacion()
        c.recibe("manda a Juan que te quiero", duenno); advanceUntilIdle()
        val p = c.pendiente as Pendiente.Confirmar
        assertTrue(p.pregunta, p.pregunta.contains("Juan Pérez"))
        c.confirma(); advanceUntilIdle()
        assertEquals("611 111 111", e.hechas.single().accion["to"])
    }

    @Test fun `elegir a alguien que no estaba en las opciones vuelve a confirmar`() = runTest {
        e.modelo["manda a Jimi que llego tarde"] = listOf(Accion("send_message", mapOf("to" to "Jimi", "text" to "llego tarde")))
        e.resultado = { if (it.accion["to"] == "Jimi") Resultado.Elige("varios", jimenas) else Resultado.Hecho("Enviado") }
        val c = conversacion()
        c.recibe("manda a Jimi que llego tarde", duenno); advanceUntilIdle()
        c.recibe("sí", duenno); advanceUntilIdle()
        assertTrue(c.pendiente is Pendiente.Elegir)
        e.contactos = jimenas + Contacto("Jimenez", "699 999 999")
        c.recibe("es Jimenez", duenno); advanceUntilIdle()
        val p = c.pendiente as Pendiente.Confirmar
        assertTrue(p.pregunta, p.pregunta.contains("Jimenez"))
        assertEquals(1, e.hechas.size)
    }

    @Test fun `lo que dice una voz desconocida no entra en el hilo`() = runTest {
        e.modelo["abre Instagram"] = listOf(Accion("open_app", mapOf("app" to "Instagram")))
        e.reformulador = { "abre Instagram" }
        val c = conversacion()
        c.recibe("abre Instagram", extranna); advanceUntilIdle()
        c.recibe("ábrelo", duenno); advanceUntilIdle()
        assertTrue(e.reformulados.toString(), e.reformulados.none { it.first.contains("abre Instagram") })
    }

    @Test fun `corregir una orden del banco no guarda sus datos`() = runTest {
        e.modelo["qué saldo tengo"] = listOf(Accion("screen_task"))
        e.modelo["apunta 3.240,15 €"] = listOf(Accion("create_note", mapOf("text" to "3.240,15 €")))
        val c = conversacion()
        c.recibe("qué saldo tengo", duenno); advanceUntilIdle()
        e.enfrente = Delante("Santander", "es.bancosantander.apps", inicio = false, nuestra = false, reservada = true)
        c.recibe("no, quería apunta 3.240,15 €", duenno, enBurbuja = true); advanceUntilIdle()
        assertEquals("create_note", hechas().last())
        assertNull(memorias.de("dueno").correccion("qué saldo tengo"))
    }

    private val temporizador = Accion("set_timer", mapOf("duration" to "cinco minutos"))

    @Test fun `corregir una orden apunta el fallo con lo que hizo y lo que se queria`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["pon un temporizador de cinco minutos"] = listOf(temporizador)
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.recibe("no, quería decir pon un temporizador de cinco minutos", duenno); advanceUntilIdle()
        assertEquals(
            listOf(com.argalla.ordenes.nucleo.Fallo("pon música", listOf(Accion("play_media")), "pon un temporizador de cinco minutos", listOf(temporizador))),
            memorias.de("dueno").fallos(),
        )
    }

    @Test fun `el boton de no era esto apunta el fallo aunque no se diga que se queria`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.noEraEsto()
        assertEquals(listOf(com.argalla.ordenes.nucleo.Fallo("pon música", listOf(Accion("play_media")), "", emptyList())), memorias.de("dueno").fallos())
    }

    @Test fun `un fallo corregido sobre el banco no se apunta`() = runTest {
        e.modelo["qué saldo tengo"] = listOf(Accion("screen_task"))
        e.modelo["apunta 3.240,15 €"] = listOf(Accion("create_note", mapOf("text" to "3.240,15 €")))
        val c = conversacion()
        c.recibe("qué saldo tengo", duenno); advanceUntilIdle()
        e.enfrente = Delante("Santander", "es.bancosantander.apps", inicio = false, nuestra = false, reservada = true)
        c.recibe("no, quería apunta 3.240,15 €", duenno, enBurbuja = true); advanceUntilIdle()
        assertTrue(memorias.de("dueno").fallos().toString(), memorias.de("dueno").fallos().isEmpty())
    }

    @Test fun `una orden dada sobre el banco no se apunta como fallo ni con el boton`() = runTest {
        e.modelo["qué saldo tengo"] = listOf(Accion("create_note", mapOf("text" to "saldo")))
        e.enfrente = Delante("Santander", "es.bancosantander.apps", inicio = false, nuestra = false, reservada = true)
        val c = conversacion()
        c.recibe("qué saldo tengo", duenno, enBurbuja = true); advanceUntilIdle()
        c.noEraEsto()
        assertTrue(memorias.de("dueno").fallos().toString(), memorias.de("dueno").fallos().isEmpty())
    }

    @Test fun `una voz desconocida no apunta fallos`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["pon un temporizador de cinco minutos"] = listOf(temporizador)
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.recibe("no, quería decir pon un temporizador de cinco minutos", extranna); advanceUntilIdle()
        assertTrue(memorias.de("dueno").fallos().isEmpty() && memorias.de("_nadie").fallos().isEmpty())
    }

    private val volumen = Accion("volume", mapOf("direction" to "up"))

    @Test fun `la correccion va a la orden que no se entendio y no a la que salio bien antes`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["sube el volumen"] = listOf(volumen)
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.recibe("sube el brillo a tope", duenno); advanceUntilIdle()
        c.recibe("no, quería decir sube el volumen", duenno); advanceUntilIdle()
        assertNull(memorias.de("dueno").correccion("pon música"))
        assertEquals(listOf(volumen), memorias.de("dueno").correccion("sube el brillo a tope"))
        assertEquals(listOf(com.argalla.ordenes.nucleo.Fallo("sube el brillo a tope", emptyList(), "sube el volumen", listOf(volumen))), memorias.de("dueno").fallos())
    }

    @Test fun `el boton y despues la orden buena dejan un solo fallo, completo`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["sube el volumen"] = listOf(volumen)
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.noEraEsto()
        c.recibe("sube el volumen", duenno); advanceUntilIdle()
        assertEquals(listOf(com.argalla.ordenes.nucleo.Fallo("pon música", listOf(Accion("play_media")), "sube el volumen", listOf(volumen))), memorias.de("dueno").fallos())
    }

    @Test fun `una correccion a medias caduca y no se queda con una orden de mas tarde`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["sube el volumen"] = listOf(volumen)
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.noEraEsto()
        e.reloj += 10 * 60_000
        c.recibe("sube el volumen", duenno); advanceUntilIdle()
        assertNull(memorias.de("dueno").correccion("pon música"))
        assertEquals("", memorias.de("dueno").fallos().single().queria)
    }

    @Test fun `si la orden que corrige tampoco sale, la siguiente no se toma por la buena`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["sube el volumen"] = listOf(volumen)
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.recibe("no, quería decir algo que no existe", duenno); advanceUntilIdle()
        c.recibe("sube el volumen", duenno); advanceUntilIdle()
        assertNull(memorias.de("dueno").correccion("pon música"))
    }

    @Test fun `no, gracias no es una correccion`() = runTest {
        e.modelo["pon música"] = listOf(Accion("play_media"))
        e.modelo["sube el volumen"] = listOf(volumen)
        val c = conversacion()
        c.recibe("pon música", duenno); advanceUntilIdle()
        c.recibe("No, gracias", duenno); advanceUntilIdle()
        c.recibe("sube el volumen", duenno); advanceUntilIdle()
        assertNull(memorias.de("dueno").correccion("pon música"))
        assertTrue(memorias.de("dueno").fallos().isEmpty())
    }
}
