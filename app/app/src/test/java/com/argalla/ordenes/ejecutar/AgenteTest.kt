package com.argalla.ordenes.ejecutar

import com.argalla.ordenes.R
import com.argalla.ordenes.memoria.CofreDePrueba
import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.nucleo.Delante
import com.argalla.ordenes.nucleo.Elemento
import com.argalla.ordenes.nucleo.Foto
import com.argalla.ordenes.nucleo.Idioma
import com.argalla.ordenes.nucleo.Pantalla
import com.argalla.ordenes.nucleo.Trozo
import com.argalla.ordenes.nucleo.Vista
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Una pantalla de guion: enseña [vista] y la cambia cuando se toca, se escribe o se mira, como diga cada prueba. */
class PantallaDeGuion(var vista: Vista, var reservada: Boolean = false) : Pantalla {
    val hecho = ArrayList<String>()
    var alTocar: (Int) -> Unit = {}
    var alMirar: (Int) -> Unit = {}
    var alDesplazar: (Boolean) -> Unit = {}
    var cargando = false
    var sinPagina = false
    private var miradas = 0

    override fun delante() = Delante(vista.app, "es.prueba." + vista.app.lowercase(), inicio = false, nuestra = false, reservada = reservada)
    override fun mira(): Foto { alMirar(++miradas); return Foto(vista, reservada, vista.elementos.filter { it.n > 0 }.associate { it.n to it.n }, lista = "lista", cargando = cargando, sinPagina = sinPagina) }
    override suspend fun todo(f: Foto) = f.vista.elementos.map { Trozo(it.texto, true, it.n) }
    override fun toca(f: Foto, n: Int) = (f.asa(n) != null).also { if (it) { hecho += "toca $n"; alTocar(n) } }
    override fun mantiene(f: Foto, n: Int) = toca(f, n)
    override fun escribe(f: Foto, n: Int, texto: String) = (f.vista.elemento(n)?.secreto == false).also { if (it) hecho += "escribe $n $texto" }
    override fun desplaza(f: Foto, abajo: Boolean) = true.also { hecho += if (abajo) "baja" else "sube"; alDesplazar(abajo) }
    override fun tocaAsa(asa: Any) = true
    override fun trae(asa: Any) = true
    override fun seVe(asa: Any): Boolean? = true
    override fun textoDe(asa: Any): String? = vista.elemento(asa as Int)?.texto
    override fun intro() = true
    override fun ve(donde: String) = true.also { hecho += "ve $donde" }
    override fun queTocaria(objetivo: String): String? = null
    override fun pulsa(objetivo: String, rotulo: String?) = false
    override fun bloqueada() = false
}

class CerebroDeGuion(vararg pasos: String, override val hay: Boolean = true) : Cerebro {
    private val cola = ArrayDeque(pasos.toList())
    var pensadas = 0
    val turnos = ArrayList<String>()
    val formatos = ArrayList<String>()
    override suspend fun prepara() = Unit
    val aparte = ArrayList<Boolean>()
    override suspend fun piensa(sistema: String, turno: String, formato: String, aparte: Boolean): String { this.aparte += aparte; pensadas++; turnos += turno; formatos += formato; return cola.removeFirstOrNull() ?: "think: ya\ndo: wait" }
    override fun descansa() = Unit
}

class TarjetaDePrueba(private val siConfirma: Boolean = true, private val respuesta: String? = "sí") : Interlocutor {
    val confirmadas = ArrayList<String>()
    val preguntadas = ArrayList<String>()
    override fun progreso(t: String) = Unit
    override suspend fun confirma(t: String): Boolean { confirmadas += t; return siConfirma }
    override suspend fun pregunta(t: String): String? { preguntadas += t; return respuesta }
    override fun final(t: String) = Unit
    override fun quita() = Unit
}

class AgenteTest {
    private val memoria = Memoria(CofreDePrueba()) { 1000L }
    private val apuntes = ArrayList<String>()

    private fun telefono(ram: Long = 12_000, alAbrir: (String) -> Unit = {}) = object : Telefono {
        override fun apps() = listOf("Ajustes", "Banco")
        override suspend fun abre(app: String) = true.also { alAbrir(app) }
        override val ramMb = ram
        override fun idioma() = Idioma.ES
    }

    private fun agente(p: Pantalla?, c: Cerebro, t: Interlocutor = TarjetaDePrueba(), tel: Telefono = telefono()) =
        Agente({ p }, c, tel, { memoria }, { t }, { id, a -> "#$id" + a.joinToString(",", "(", ")") }, { texto, reservado -> apuntes += if (reservado) "(reservado)" else texto }, kotlin.coroutines.EmptyCoroutineContext)

    private val wifi = Elemento(1, "switch", "Wi-Fi", estado = "now active", puesto = true)
    private fun ajustes(vararg e: Elemento) = Vista("Ajustes", e.toList())

    @Test fun `hace la tarea, dice el resultado y guarda el recorrido por rotulos`() = runTest {
        val p = PantallaDeGuion(ajustes(wifi))
        p.alTocar = { p.vista = ajustes(wifi.copy(estado = "now inactive", puesto = false)) }
        // sin app delante, el primer paso abre la app sin pasar por la pantalla de inicio
        val c = CerebroDeGuion("think: en ajustes\ndo: open \"Ajustes\"", "think: wifi encendido\ndo: turn_off 1", "think: ya está\ndo: done \"Wi-Fi apagado\"")
        val r = agente(p, c).hace("apaga el wifi", emptyList())
        assertEquals(Resultado.Hecho("Wi-Fi apagado"), r)
        assertEquals(listOf("toca 1"), p.hecho)
        assertNotNull(memoria.recorrido("apaga el wifi"))
    }

    @Test fun `un done que dice que no pudo no guarda el recorrido`() = runTest {
        val p = PantallaDeGuion(ajustes(wifi))
        p.alTocar = { p.vista = ajustes(wifi.copy(estado = "now inactive", puesto = false)) }
        val c = CerebroDeGuion("think: en ajustes\ndo: open \"Ajustes\"", "think: wifi\ndo: turn_off 1", "think: no\ndo: done \"No he podido apagar el Wi-Fi\"")
        agente(p, c).hace("apaga el wifi", emptyList())
        assertNull(memoria.recorrido("apaga el wifi"))
    }

    @Test fun `un recorrido repetido que acaba en no he podido se olvida`() = runTest {
        val p = PantallaDeGuion(ajustes(wifi))
        p.alTocar = { p.vista = ajustes(wifi.copy(estado = "now inactive", puesto = false)) }
        agente(p, CerebroDeGuion("think: en ajustes\ndo: open \"Ajustes\"", "think: wifi\ndo: turn_off 1", "think: ya\ndo: done \"Wi-Fi apagado\"")).hace("apaga el wifi", emptyList())
        assertNotNull(memoria.recorrido("apaga el wifi"))
        p.vista = ajustes(wifi)
        agente(p, CerebroDeGuion("think: no\ndo: done \"I could not turn off the Wi-Fi.\"", "think: no\ndo: done \"I could not turn off the Wi-Fi.\"")).hace("apaga el wifi", emptyList())
        assertNull(memoria.recorrido("apaga el wifi"))
    }

    @Test fun `sin app delante un saludo se contesta sin tocar nada`() = runTest {
        val p = PantallaDeGuion(ajustes(wifi))
        val c = CerebroDeGuion("think: saludo\ndo: done \"¡Hola! ¿Qué necesitas?\"")
        assertEquals(Resultado.Hecho("¡Hola! ¿Qué necesitas?"), agente(p, c).hace("hola", emptyList()))
        assertTrue(p.hecho.isEmpty())
        assertEquals(1, c.pensadas)
    }

    @Test fun `lo que no cambio nada en una pantalla no se vuelve a hacer en ella`() = runTest {
        val p = PantallaDeGuion(ajustes(Elemento(1, "button", "Nada")))
        val c = CerebroDeGuion("think: x\ndo: open \"Ajustes\"", "think: x\ndo: tap 1", "think: x\ndo: tap 1", "think: ya\ndo: done \"No hay nada\"")
        assertEquals(Resultado.Hecho("No hay nada"), agente(p, c).hace("pulsa nada", emptyList()))
        // el segundo «tap 1» no se hace: la primera vez no cambió nada en esta misma pantalla
        assertEquals(listOf("toca 1"), p.hecho)
    }

    @Test fun `una respuesta con un numero que no salio en ninguna pantalla se avisa una vez`() = runTest {
        val p = PantallaDeGuion(Vista("Tareas", listOf(Elemento(0, "text", "7 tasks"))))
        val c = CerebroDeGuion("think: x\ndo: open \"Tareas\"", "think: x\ndo: done \"Tienes 12 tareas\"", "think: x\ndo: done \"Tienes 7 tareas\"")
        assertEquals(Resultado.Hecho("Tienes 7 tareas"), agente(p, c).hace("cuántas tareas tengo", emptyList()))
        assertTrue(apuntes.any { "SIN ANCLA" in it })
    }

    @Test fun `lo aprendido se repite sin preguntar al modelo`() = runTest {
        memoria.aprendeRecorrido("apaga el wifi", listOf(com.argalla.ordenes.memoria.PasoGuardado("apaga", "Ajustes", "switch", "Wi-Fi")), "x")
        val p = PantallaDeGuion(ajustes(wifi))
        p.alTocar = { p.vista = ajustes(wifi.copy(estado = "now inactive", puesto = false)) }
        val c = CerebroDeGuion("think: ya está\ndo: done \"Hecho\"")
        assertEquals(Resultado.Hecho("Hecho"), agente(p, c).hace("apaga el wifi", emptyList()))
        assertTrue("toca 1" in p.hecho)
        // solo se le pregunta al final, para ver si ha terminado
        assertEquals(1, c.pensadas)
    }

    @Test fun `con un campo de contrasena delante no escribe, espera al duenno y si no llega lo deja`() = runTest {
        val p = PantallaDeGuion(Vista("Banco", listOf(Elemento(1, "field", "", secreto = false), Elemento(2, "field", "", secreto = true))))
        // la pantalla pide contraseña: el agente espera al dueño, y si no la pone en dos minutos lo deja
        val r = agente(p, CerebroDeGuion("think: x\ndo: type 2 \"1234\"")).hace("entra en el banco", emptyList())
        assertEquals(Resultado.Error("#${R.string.a_sin_identidad}()"), r)
        assertTrue(p.hecho.none { it.startsWith("escribe") })
    }

    @Test fun `lo delicado se confirma, y si el duenno dice que no se para`() = runTest {
        val p = PantallaDeGuion(Vista("Tienda", listOf(Elemento(1, "button", "Pagar 23,10 €"))))
        val t = TarjetaDePrueba(siConfirma = false)
        val r = agente(p, CerebroDeGuion("think: tienda\ndo: open \"Tienda\"", "think: pago\ndo: tap 1"), t).hace("compra pan", emptyList())
        assertEquals(Resultado.Error("#${R.string.a_parado}()"), r)
        assertEquals(1, t.confirmadas.size)
        assertFalse("toca 1" in p.hecho)
    }

    @Test fun `si la pantalla cambia mientras se confirma, no toca lo que haya ahora`() = runTest {
        val p = PantallaDeGuion(Vista("Correo", listOf(Elemento(1, "button", "Eliminar mensaje de Ana"))))
        val t = object : Interlocutor by TarjetaDePrueba() {
            // mientras el dueño decide, la lista se refresca y en el mismo sitio queda otro mensaje
            override suspend fun confirma(t: String): Boolean { p.vista = Vista("Correo", listOf(Elemento(1, "button", "Eliminar mensaje de Luis"))); return true }
        }
        val c = CerebroDeGuion("think: x\ndo: tap 1", "think: ya\ndo: done \"Hecho\"")
        agente(p, c, t).hace("borra el mensaje de Ana", emptyList())
        assertFalse("toca 1" in p.hecho)
    }

    @Test fun `tras confirmar Intro, si ya no esta el mismo campo, no lo pulsa`() = runTest {
        val campoAna = Elemento(1, "field", "hola", id = "chat_ana", enfocado = true)
        val p = PantallaDeGuion(Vista("Chat", listOf(campoAna)))
        var intros = 0
        val pantalla = object : Pantalla by p { override fun intro() = true.also { intros++ } }
        val t = object : Interlocutor by TarjetaDePrueba() {
            override suspend fun confirma(t: String): Boolean { p.vista = Vista("Chat", listOf(campoAna.copy(id = "chat_luis"))); return true }
        }
        val c = CerebroDeGuion("think: x\ndo: enter", "think: ya\ndo: done \"Hecho\"")
        Agente({ pantalla }, c, telefono(), { memoria }, { t }, { id, a -> "#$id" }, { _, _ -> }, kotlin.coroutines.EmptyCoroutineContext).hace("envía hola a Ana", emptyList())
        assertEquals(0, intros)
    }

    @Test fun `no pregunta al duenno donde estan las cosas`() = runTest {
        val p = PantallaDeGuion(ajustes(wifi))
        val t = TarjetaDePrueba()
        val c = CerebroDeGuion("think: x\ndo: ask \"¿Dónde está el wifi?\"", "think: ya\ndo: done \"Está encendido\"")
        assertEquals(Resultado.Hecho("Está encendido"), agente(p, c, t).hace("¿está el wifi?", emptyList()))
        assertTrue(t.preguntadas.isEmpty())
    }

    @Test fun `si repite el mismo paso sin que cambie nada, se rinde`() = runTest {
        val p = PantallaDeGuion(Vista("Tienda", listOf(Elemento(1, "button", "Ver más"))))
        val r = agente(p, CerebroDeGuion(*Array(10) { "think: x\ndo: tap 1" })).hace("busca algo", emptyList())
        assertEquals(Resultado.Error("#${R.string.a_rendido}()"), r)
    }

    @Test fun `de una app reservada el resultado sale marcado y no se guarda el recorrido`() = runTest {
        val p = PantallaDeGuion(Vista("Banco", listOf(Elemento(1, "button", "Movimientos"), Elemento(0, "text", "Saldo 1.234,56 €"))), reservada = true)
        p.alTocar = { p.vista = Vista("Banco", listOf(Elemento(0, "text", "Mercadona -50,00 €"))) }
        val c = CerebroDeGuion("think: x\ndo: tap 1", "think: ya\ndo: done \"Saldo 1.234,56 €\"")
        val r = agente(p, c).hace("dime el saldo", emptyList())
        assertEquals(Resultado.Hecho("Saldo 1.234,56 €", reservado = true), r)
        assertNull(memoria.recorrido("dime el saldo"))
        // en el registro no queda nada de lo que se vio
        assertTrue(apuntes.none { "1.234" in it || "Mercadona" in it })
    }

    @Test fun `espera a que el duenno ponga la huella y sigue`() = runTest {
        val pin = Vista("Banco", listOf(Elemento(0, "text", "Usa tu huella para continuar")))
        val p = PantallaDeGuion(pin)
        p.alMirar = { n -> if (n > 6) p.vista = Vista("Banco", listOf(Elemento(1, "button", "Movimientos"))) }
        val r = agente(p, CerebroDeGuion("think: ya\ndo: done \"Dentro\"")).hace("entra en el banco", emptyList())
        assertEquals(Resultado.Hecho("Dentro"), r)
    }

    @Test fun `si la huella no llega, lo aprendido no se olvida`() = runTest {
        memoria.aprendeRecorrido("entra en el banco", listOf(com.argalla.ordenes.memoria.PasoGuardado("pulsa", "Banco", "button", "Movimientos")), "x")
        val p = PantallaDeGuion(Vista("Banco", listOf(Elemento(0, "text", "Usa tu huella para continuar"))))
        val r = agente(p, CerebroDeGuion()).hace("entra en el banco", emptyList())
        assertEquals(Resultado.Error("#${R.string.a_sin_identidad}()"), r)
        assertNotNull(memoria.recorrido("entra en el banco"))
    }

    @Test fun `desde aqui no vuelve a la pantalla de inicio`() = runTest {
        val p = PantallaDeGuion(ajustes(wifi))
        agente(p, CerebroDeGuion("think: ya\ndo: done \"Sí\"")).hace("¿está el wifi?", emptyList(), aqui = true)
        assertTrue(p.hecho.none { it == "ve home" })
    }

    @Test fun `solo esta disponible con pantalla, modelo y memoria de sobra`() {
        assertTrue(agente(PantallaDeGuion(ajustes()), CerebroDeGuion()).disponible())
        assertFalse(agente(null, CerebroDeGuion()).disponible())
        assertFalse(agente(PantallaDeGuion(ajustes()), CerebroDeGuion(hay = false)).disponible())
        assertFalse(agente(PantallaDeGuion(ajustes()), CerebroDeGuion(), tel = telefono(ram = 5_000)).disponible())
    }

    // ---------- en chats y al leer (plan de conversación, C2, C3 y D1) ----------

    @Test fun `no escribe en un chat lo que no dijo el duenno y le deja preguntar`() = runTest {
        val p = PantallaDeGuion(com.argalla.ordenes.nucleo.GuionAgenteTest.whatsappGrupo)
        val t = TarjetaDePrueba(respuesta = "que traiga pan")
        val c = CerebroDeGuion(
            "think: x\ndo: type 14 \"Hola, ¿podrías por favor pedirme [lo que necesites]?\"",
            "think: falta el texto\ndo: ask \"¿Qué quieres que escriba?\"",
            "think: x\ndo: type 14 \"que traiga pan\"",
            "think: escrito\ndo: done \"Escrito\"",
        )
        val r = agente(p, c, t).hace("escribe un mensaje pidió algo para mí", emptyList(), aqui = true)
        assertEquals(Resultado.Hecho("Escrito"), r)
        assertEquals(listOf("escribe 14 que traiga pan"), p.hecho)
        assertEquals(listOf("¿Qué quieres que escriba?"), t.preguntadas)
        assertTrue(c.turnos[1], c.turnos[1].contains("did not type"))
    }

    @Test fun `con el chat pedido abierto se le dice que escriba ahi`() = runTest {
        val p = PantallaDeGuion(com.argalla.ordenes.nucleo.GuionAgenteTest.instagramChat)
        val c = CerebroDeGuion("think: x\ndo: type 10 \"este eres tú\"", "think: ya\ndo: done \"Escrito\"")
        agente(p, c).hace("escríbele a Pedro vilas este eres tú", emptyList(), aqui = true)
        assertTrue(c.turnos[0], c.turnos[0].contains("the chat \"Vilas\" is already open"))
        assertEquals(listOf("escribe 10 este eres tú"), p.hecho)
    }

    // ---------- leer y resumir (plan de conversación, D2 y D4) ----------

    private fun pagina(vararg t: String, sigue: Boolean = false) = Vista("Samsung Browser", t.map { Elemento(0, "text", it) }, sigue = sigue)

    @Test fun `resume varias pantallas bajando, sin tocar nada y vuelve donde estaba`() = runTest {
        val hojas = listOf(pagina("Titular", "Uno", sigue = true), pagina("Uno", "Dos", sigue = true).copy(alPrincipio = false), pagina("Dos", "Votaron 37").copy(alPrincipio = false))
        var i = 0
        val p = PantallaDeGuion(hojas[0])
        p.alDesplazar = { abajo -> i = (i + if (abajo) 1 else -1).coerceIn(0, 2); p.vista = hojas[i] }
        val c = CerebroDeGuion("answer: Es una votación con 37 votos.")
        val r = agente(p, c).hace("resume el texto de la pantalla", emptyList(), aqui = true)
        assertEquals(Resultado.Hecho("Es una votación con 37 votos."), r)
        assertEquals(listOf("baja", "baja", "sube", "sube"), p.hecho)
        assertTrue(c.turnos.single(), c.turnos.single().contains("Titular\nUno\nDos\nVotaron 37"))
        assertTrue(c.aparte.single())
    }

    @Test fun `que ves mira solo lo que hay delante`() = runTest {
        val p = PantallaDeGuion(pagina("Titular", sigue = true))
        val r = agente(p, CerebroDeGuion("answer: Un titular.")).hace("¿qué ves?", emptyList(), aqui = true)
        assertEquals(Resultado.Hecho("Un titular."), r)
        assertTrue(p.hecho.isEmpty())
    }

    @Test fun `espera a que la pagina traiga su texto antes de leer`() = runTest {
        val p = PantallaDeGuion(Vista("Chrome", listOf(Elemento(1, "field", "google.com", pista = "Buscar"))))
        p.cargando = true
        p.alMirar = { n -> if (n > 5) { p.cargando = false; p.vista = pagina("La noticia") } }
        val c = CerebroDeGuion("answer: Una noticia.")
        agente(p, c).hace("resume esto", emptyList(), aqui = true)
        assertTrue(c.turnos.single(), "La noticia" in c.turnos.single())
    }

    @Test fun `sin nada que leer lo dice sin preguntar al modelo ni salir de la app`() = runTest {
        val p = PantallaDeGuion(Vista("Samsung Browser", emptyList()))
        val c = CerebroDeGuion()
        assertEquals(Resultado.Error("#${R.string.a_sin_texto}()"), agente(p, c).hace("resume el texto de la pantalla", emptyList(), aqui = true))
        assertEquals(0, c.pensadas)
        assertTrue(p.hecho.isEmpty())
    }

    @Test fun `un texto largo se resume por partes y luego entero`() = runTest {
        val p = PantallaDeGuion(pagina(*Array(150) { "Párrafo $it " + "texto ".repeat(15) }))
        val c = CerebroDeGuion("answer: parte uno", "answer: parte dos", "answer: parte tres", "answer: Todo junto.")
        assertEquals(Resultado.Hecho("Todo junto."), agente(p, c).hace("resume esto", emptyList(), aqui = true))
        assertEquals(4, c.pensadas)
        assertTrue(c.turnos.last(), listOf("parte uno", "parte dos", "parte tres").all { it in c.turnos.last() })
    }

    @Test fun `lo leido en el banco no se apunta y al bajar no pasa a otra app`() = runTest {
        val p = PantallaDeGuion(Vista("Banco", listOf(Elemento(0, "text", "Saldo 1.234,56 €")), sigue = true), reservada = true)
        p.alDesplazar = { p.vista = Vista("Otra", listOf(Elemento(0, "text", "Ajeno"))) }
        val c = CerebroDeGuion("answer: Tienes 1.234,56 €.")
        assertEquals(Resultado.Hecho("Tienes 1.234,56 €.", reservado = true), agente(p, c).hace("resume esto", emptyList(), aqui = true))
        assertTrue(apuntes.none { "1.234" in it })
        assertFalse(c.turnos.single(), "Ajeno" in c.turnos.single())
    }

    @Test fun `un numero inventado en el resumen se corrige una vez`() = runTest {
        val p = PantallaDeGuion(pagina("Votaron 37 personas"))
        val c = CerebroDeGuion("answer: Votaron 52.", "answer: Votaron 37.")
        assertEquals(Resultado.Hecho("Votaron 37."), agente(p, c).hace("resume esto", emptyList(), aqui = true))
    }

    @Test fun `una respuesta con nombres que no estan escritos vale si no inventa cifras`() = runTest {
        val p = PantallaDeGuion(pagina("The United States voted"))
        val c = CerebroDeGuion("answer: Ha votado Estados Unidos.", "answer: Ha votado Estados Unidos.")
        assertEquals(Resultado.Hecho("Ha votado Estados Unidos."), agente(p, c).hace("resume esto", emptyList(), aqui = true))
    }

    @Test fun `con el navegador sin entregar la pagina no resume la barra de direcciones`() = runTest {
        val p = PantallaDeGuion(Vista("Samsung Browser", listOf(Elemento(1, "field", "google.com", pista = "Dirección"), Elemento(2, "button", "Marcadores"))))
        p.sinPagina = true
        val c = CerebroDeGuion()
        assertEquals(Resultado.Error("#${R.string.a_sin_texto}()"), agente(p, c).hace("resume esto", emptyList(), aqui = true))
        assertEquals(0, c.pensadas)
    }

    @Test fun `no da atras si la pantalla buena llego mientras pensaba`() = runTest {
        val p = PantallaDeGuion(Vista("Tienda", listOf(Elemento(1, "button", "Ver más"))))
        val buena = Vista("Tienda", listOf(Elemento(0, "text", "Pedido 77")))
        val guion = CerebroDeGuion("think: nada\ndo: back", "think: ya\ndo: done \"Pedido 77\"")
        val c = object : Cerebro by guion {
            override suspend fun piensa(sistema: String, turno: String, formato: String, aparte: Boolean) = guion.piensa(sistema, turno, formato, aparte).also { p.vista = buena }
        }
        assertEquals(Resultado.Hecho("Pedido 77"), agente(p, guion).let { Agente({ p }, c, telefono(), { memoria }, { TarjetaDePrueba() }, { id, _ -> "#$id" }, { _, _ -> }, kotlin.coroutines.EmptyCoroutineContext) }.hace("busca el pedido", emptyList(), aqui = true))
        assertTrue(p.hecho.toString(), "ve back" !in p.hecho)
    }

    @Test fun `con un reloj que cambia cada segundo tambien puede dar atras`() = runTest {
        val p = PantallaDeGuion(Vista("Reloj", listOf(Elemento(0, "text", "0"))))
        p.alMirar = { n -> p.vista = Vista("Reloj", listOf(Elemento(0, "text", "$n"))) }
        val c = CerebroDeGuion("think: x\ndo: back", "think: x\ndo: back", "think: ya\ndo: done \"Hecho\"")
        agente(p, c).hace("sal de aquí", emptyList(), aqui = true)
        assertEquals(1, p.hecho.count { it == "ve back" })
    }

    // ---------- la lista de apps (E2) ----------

    @Test fun `las apps van al empezar y tras no poder abrir una, no en cada paso`() = runTest {
        val p = PantallaDeGuion(ajustes(wifi))
        p.alTocar = { p.vista = ajustes(wifi.copy(estado = "now inactive", puesto = false)) }
        val tel = object : Telefono by telefono() { override suspend fun abre(app: String) = app == "Ajustes" }
        val c = CerebroDeGuion("think: x\ndo: open \"Ajustes\"", "think: x\ndo: open \"Relok\"", "think: x\ndo: turn_off 1", "think: ya\ndo: done \"Hecho\"")
        agente(p, c, tel = tel).hace("apaga el wifi", emptyList())
        assertEquals(listOf(true, false, true, false), c.turnos.map { "Installed apps: Ajustes, Banco" in it })
    }
}
