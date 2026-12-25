package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BusquedaTest {
    @Test fun `saca palabra, cantidad y mes de la orden`() {
        val c = Busqueda.consulta("Busca si hay un movimiento de 50 euros de Mercadona en noviembre")
        assertEquals(listOf("mercadona"), c.palabras)
        assertEquals(listOf(50.0), c.cantidades)
        assertEquals(listOf(11), c.meses)
    }

    @Test fun `cantidades dichas con palabras y con decimales`() {
        assertEquals(listOf(50.0), Busqueda.consulta("busca un cargo de cincuenta euros").cantidades)
        assertEquals(listOf(35.0), Busqueda.consulta("hay algún pago de treinta y cinco euros").cantidades)
        assertEquals(listOf(2500.0), Busqueda.consulta("find a payment of two thousand five hundred").cantidades)
        assertEquals(listOf(2500.0), Busqueda.consulta("busca dos mil quinientos euros").cantidades)
        assertEquals(listOf(640.0), Busqueda.consulta("busca seiscientos cuarenta euros").cantidades)
        assertEquals(listOf(3.5), Busqueda.consulta("busca un cargo de tres con cincuenta").cantidades)
        assertEquals(listOf(12.99), Busqueda.consulta("busca un cargo de 12,99").cantidades)
        assertEquals(listOf(120.0), Busqueda.consulta("busca ciento veinte euros").cantidades)
    }

    @Test fun `sin nada concreto, la palabra generica es lo que se busca`() {
        assertEquals(listOf("transferencia"), Busqueda.consulta("busca una transferencia").palabras)
        assertTrue(Busqueda.consulta("busca").vacia)
    }

    @Test fun `lee cantidades escritas a la espanola y a la inglesa`() {
        assertTrue(1250.0 in Busqueda.cantidades("-1.250,00 €"))
        assertTrue(1250.0 in Busqueda.cantidades("$1,250.00"))
        assertTrue(50.0 in Busqueda.cantidades("Mercadona -50,00 € 3 nov"))
        assertTrue(1250.0 in Busqueda.cantidades("1.250") && 1.25 in Busqueda.cantidades("1.250"))
        assertTrue(1250.0 in Busqueda.cantidades("1 250,00 EUR"))
    }

    @Test fun `una fila casa si tiene todo lo pedido`() {
        val c = Busqueda.consulta("busca un movimiento de 50 euros de Mercadona")
        assertTrue(Busqueda.casa(c, "MERCADONA S.A., -50,00 €, 3 nov"))
        assertFalse(Busqueda.casa(c, "MERCADONA S.A., -150,00 €, 3 nov"))
        assertFalse(Busqueda.casa(c, "Carrefour, -50,00 €"))
        assertFalse(Busqueda.casa(c, "Mercadona, -50,50 €"))
    }

    @Test fun `el mes puede estar en la fila o en el rotulo de antes`() {
        val c = Busqueda.consulta("hay algún pago de Mercadona en noviembre")
        assertTrue(Busqueda.casa(c, "Mercadona · 03/11/2026 · -23,10 €"))
        assertTrue(Busqueda.casa(c, "Mercadona -23,10 €", "Noviembre 2026"))
        assertTrue(Busqueda.casa(c, "Mercadona, 3 nov, -23,10 €"))
        assertFalse(Busqueda.casa(c, "Mercadona · 03/10/2026 · -23,10 €", "Octubre 2026"))
    }

    @Test fun `ni horas, ni fechas, ni dias de la semana se confunden`() {
        val c = Busqueda.consulta("busca un cargo de 50 euros")
        assertFalse(Busqueda.casa(c, "Llamada perdida 12:50"))
        assertTrue(Busqueda.cantidades("03.11.2026").isEmpty())
        val marzo = Busqueda.consulta("busca los pagos de marzo")
        assertFalse(Busqueda.casa(marzo, "Farmacia, visto 2 days ago, -12.11 €"))
        assertTrue(Busqueda.casa(marzo, "Farmacia · 14 mar · -9,00 €"))
        val nov = Busqueda.consulta("busca algo de la farmacia en noviembre")
        assertFalse(Busqueda.casa(nov, "Farmacia -12.11 €"))
        assertTrue(Busqueda.nombraMes("Noviembre 2026"))
        assertFalse(Busqueda.nombraMes("Mercadona -50,00 €"))
    }

    @Test fun `el relleno de la frase no se busca`() {
        assertEquals(listOf("gimnasio"), Busqueda.consulta("busca si me han cobrado el gimnasio").palabras)
    }

    @Test fun `encuentra filas sueltas, y si no, casillas seguidas`() {
        val c = Busqueda.consulta("busca un movimiento de 50 euros de Mercadona")
        val filas = listOf("Carrefour -12,00 €", "Mercadona -50,00 € 3 nov", "Gadis -50,00 €")
        assertEquals(listOf(Encontrado(1, "Mercadona -50,00 € 3 nov")), Busqueda.encuentra(c, filas))
        // concepto, fecha e importe en casillas distintas
        val sueltas = listOf("Carrefour", "02/11/2026", "-12,00 €", "Mercadona", "03/11/2026", "-50,00 €")
        assertEquals(listOf(Encontrado(3, "Mercadona · 03/11/2026 · -50,00 €")), Busqueda.encuentra(c, sueltas))
    }

    @Test fun `no repite lo ya dicho, y si las filas ya se dijeron no junta casillas`() {
        val c = Busqueda.consulta("busca algo de Netflix")
        val filas = listOf("Netflix -9,99 €", "Spotify -10,99 €", "Netflix -12,99 €")
        assertEquals(listOf(Encontrado(2, "Netflix -12,99 €")), Busqueda.encuentra(c, filas, setOf(0)))
        assertEquals(emptyList<Encontrado>(), Busqueda.encuentra(c, filas, setOf(0, 2)))
        // dos iguales: dicha una, queda la otra
        val dos = listOf("Netflix -12,99 €", "Spotify", "Netflix -12,99 €")
        assertEquals(listOf(Encontrado(2, "Netflix -12,99 €")), Busqueda.encuentra(c, dos, setOf(0)))
    }

    @Test fun `el mes sale del rotulo de fecha mas cercano`() {
        val c = Busqueda.consulta("hay algún pago de Mercadona en noviembre")
        val l = listOf("Noviembre 2026", "Mercadona -23,10 €", "Octubre 2026", "Mercadona -8,00 €")
        assertEquals(listOf(Encontrado(1, "Mercadona -23,10 €")), Busqueda.encuentra(c, l))
    }

    @Test fun `la fecha de una fila es la suya, no la de la fila de arriba`() {
        val c = Busqueda.consulta("busca algo de Mercadona en diciembre")
        assertEquals(emptyList<Encontrado>(), Busqueda.encuentra(c, listOf("Lidl, 01/12/2026, -5,00 €", "Mercadona, 30/11/2026, -50,00 €")))
        // el rótulo de mes vale aunque esté lejos
        val l = listOf("Noviembre 2026") + List(8) { "Gasto $it -1,00 €" } + "Mercadona -8,00 €"
        assertEquals(1, Busqueda.encuentra(Busqueda.consulta("hay algo de Mercadona en noviembre"), l).size)
    }

    @Test fun `no junta casillas de dos filas, pero si la fecha con su fila`() {
        val c = Busqueda.consulta("busca un movimiento de 50 euros de Mercadona")
        assertEquals(emptyList<Encontrado>(), Busqueda.encuentra(c, listOf("Mercadona", "-23,10 €", "Lidl", "-50,00 €")))
        // la casilla de la fecha no es un importe
        val nov = Busqueda.consulta("busca 50 euros de Mercadona en noviembre")
        assertEquals(listOf(Encontrado(0, "Mercadona · 24 nov · -50,00 €")), Busqueda.encuentra(nov, listOf("Mercadona", "24 nov", "-50,00 €", "Lidl", "25 nov", "-5,00 €")))
        // con casillas sueltas, la fecha de la fila de arriba no es la suya
        val dic = Busqueda.consulta("busca algo de Mercadona en diciembre")
        assertEquals(emptyList<Encontrado>(), Busqueda.encuentra(dic, listOf("Lidl", "1 dic", "-5,00 €", "Mercadona", "30 nov", "-50,00 €")))
    }

    @Test fun `fechas y horas no son cantidades, los importes con barra si`() {
        assertFalse(Busqueda.casa(Busqueda.consulta("busca un cargo de 12 euros"), "Gadis 03/12/2026 -8,00 €"))
        assertTrue(Busqueda.casa(Busqueda.consulta("busca un cargo de 12 euros"), "Gadis 03/12/2026 -12,00 €"))
        assertEquals(listOf(10.99), Busqueda.cantidades("Spotify 10,99/mes"))
        assertTrue(9.99 in Busqueda.cantidades("$9.99/month"))
        assertEquals(listOf(12.5, 13.0), Busqueda.cantidades("12,50-13,00"))
        assertTrue(Busqueda.cantidades("Llamada a las 12:50").isEmpty())
        assertTrue(50.0 in Busqueda.cantidades("-50,00 €"))
    }

    @Test fun `un mes en el concepto no es la fecha de la fila`() {
        val c = Busqueda.consulta("busca 12 euros en noviembre")
        assertEquals(listOf(Encontrado(1, "Bar Mayo -12,00 €")), Busqueda.encuentra(c, listOf("Noviembre 2026", "Bar Mayo -12,00 €")))
        // un rótulo largo también vale
        assertEquals(1, Busqueda.encuentra(c, listOf("Miércoles, 25 de noviembre de 2026", "Gadis -12,00 €")).size)
        // «May» suelto es mayo; en una frase, no
        assertTrue(Busqueda.nombraMes("May 2026"))
        assertFalse(Busqueda.nombraMes("Payments may take two days"))
    }

    @Test fun `las palabras cortas tienen que estar enteras`() {
        val c = Busqueda.consulta("busca algo de ING")
        assertTrue(Busqueda.casa(c, "Transferencia ING Direct"))
        assertFalse(Busqueda.casa(c, "Ingreso en efectivo"))
    }

    @Test fun `no distingue tildes ni mayusculas`() {
        assertTrue(Busqueda.casa(Busqueda.consulta("busca a Lucía"), "LUCIA PRIETO"))
    }
}

class ContextoTest {
    private fun r(orden: String, vararg a: Accion, busqueda: Boolean = false, hallazgos: Boolean = false) = Contexto.encamina(orden, a.toList(), busqueda, hallazgos).map { it.nombre }

    @Test fun `buscar con una app delante es buscar en esa pantalla`() {
        assertEquals(listOf("find_on_screen"), r("busca si hay un movimiento de 50 euros", Accion("web_search", mapOf("query" to "movimiento de 50 euros"))))
        assertEquals(listOf("find_on_screen"), r("¿Hay algún cargo de Mercadona?", Accion("chat")))
        assertEquals(listOf("find_on_screen"), r("find a payment of 20 dollars", Accion("screen_task")))
        assertEquals(listOf("find_on_screen"), r("busca a Lucía", Accion("find_contact", mapOf("name" to "Lucía"))))
        // el modelo pequeño no conoce «busca… en pantalla» y a veces lo toma por otra cosa: el verbo manda
        assertEquals(listOf("find_on_screen"), r("busca si hay algo de bluetooth", Accion("toggle", mapOf("setting" to "bluetooth", "state" to "on"))))
        assertEquals(listOf("show_alarms"), r("dime si tengo alguna alarma", Accion("show_alarms")))
        // «¿tengo algún mensaje?» es del teléfono aunque haya una app delante
        assertEquals(listOf("read_messages"), r("¿tengo algún mensaje?", Accion("read_messages")))
        assertEquals(listOf("play_media"), r("busca Bohemian Rhapsody en Spotify", Accion("play_media", mapOf("query" to "Bohemian Rhapsody", "app" to "Spotify"))))
        assertEquals(listOf("find_on_screen"), r("buscar Mercadona", Accion("web_search", mapOf("query" to "Mercadona"))))
        assertEquals(listOf("find_on_screen"), r("busca"))
        assertEquals(listOf("play_media"), r("busca música de Queen", Accion("play_media", mapOf("query" to "Queen"))))
        // «busca algo de la ferretería» dentro del banco es un movimiento, no un sitio: sin «cerca», manda la pantalla
        assertEquals(listOf("find_on_screen"), r("busca algo de la ferretería", Accion("find_nearby", mapOf("query" to "ferretería"))))
    }

    @Test fun `lo que es del telefono o de internet no cambia`() {
        assertEquals(listOf("web_search"), r("busca en internet el tiempo en Vigo", Accion("web_search", mapOf("query" to "el tiempo en Vigo"))))
        assertEquals(listOf("find_nearby"), r("busca una farmacia cerca", Accion("find_nearby", mapOf("query" to "farmacia"))))
        assertEquals(listOf("web_search"), r("busca en google recetas de pulpo", Accion("web_search", mapOf("query" to "recetas de pulpo"))))
        assertEquals(listOf("find_on_screen"), r("busca youtube", Accion("open_app", mapOf("app" to "youtube"))))
        assertEquals(listOf("set_timer"), r("pon un temporizador de 5 minutos", Accion("set_timer", mapOf("duration" to "5 minutos"))))
        assertEquals(listOf("chat"), r("gracias", Accion("chat")))
        assertEquals(listOf("toggle", "volume"), r("enciende la linterna y sube el volumen", Accion("toggle"), Accion("volume")))
    }

    @Test fun `seguir buscando y abrir lo encontrado`() {
        assertEquals(listOf("find_on_screen"), r("¿hay más?", Accion("chat"), busqueda = true))
        assertEquals(listOf("find_on_screen"), r("sigue buscando", busqueda = true))
        assertEquals(listOf("open_found"), r("ábrelo", Accion("open_app", mapOf("app" to "lo")), busqueda = true, hallazgos = true))
        assertEquals(listOf("open_found"), r("abre el segundo", busqueda = true, hallazgos = true))
        assertEquals(1, Contexto.cual("abre el segundo"))
        // sin búsqueda anterior, «ábrelo» no es nada de esto
        assertEquals(listOf("screen_task"), r("ábrelo"))
    }

    @Test fun `lo que se dijo de verdad en el S25`() {
        // «puedes ver la ventana de Google» con Google delante: es sobre la pantalla, no una búsqueda en internet
        assertEquals(listOf("screen_task"), r("puedes ver la ventana de Google", Accion("web_search")))
        assertEquals(listOf("screen_task"), r("busca la información más importante", Accion("web_search")))
        // «busca lo último de El País»: primero en la pantalla, y si no está, en internet con lo que hay que buscar
        val l = Contexto.encamina("busca lo último de El País", listOf(Accion("web_search")), false, false)
        assertEquals("find_on_screen", l.single().nombre)
        assertEquals("lo último de El País", l.single()["web"])
        assertEquals("el país", Contexto.queBuscar("busca el país en google"))
        assertEquals(listOf("screen_task"), r("¿ves lo que tengo en pantalla?", Accion("web_search")))
        assertEquals(listOf("screen_task"), r("ves lo que tengo abierto", Accion("chat")))
        assertTrue(Contexto.esVerPantalla("¿puedes ver lo que tengo abierto?"))
        assertTrue(Contexto.esRelleno("Hola"))
        assertTrue(Contexto.esRelleno("a ver"))
        assertFalse(Contexto.esRelleno("hola qué tiempo hace"))
    }

    @Test fun `lo que el modelo pequeno no entiende va al agente, sobre esta pantalla`() {
        assertEquals(listOf("screen_task"), r("marca este correo como leído"))
        assertEquals(listOf("screen_task"), r("¿cuánto suma lo que hay aquí?", Accion("chat")))
    }
}
