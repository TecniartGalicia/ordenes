package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Del paquete solo salen las palabras de orden que la app conoce y los datos que no nombran a nadie. */
class PaqueteTest {
    private val conocidas = setOf(
        "manda", "a", "que", "por", "de", "la", "el", "con", "escribele", "llama", "al", "y", "escribe", "pon", "un", "temporizador", "minutos", "cronometra",
        "llevame", "whatsapp", "mi", "es", "apunta", "cita", "busca", "en", "anade", "lista", "pulsa", "alarma", "las", "enciende", "wifi",
    )
    private fun limpio(dicho: String, vararg hizo: Accion, queria: String = "", bien: List<Accion> = emptyList()) =
        Paquete.anonimo(Fallo(dicho, hizo.toList(), queria, bien), conocidas)
    private fun a(nombre: String, vararg d: Pair<String, String>) = Accion(nombre, d.toMap())

    @Test fun `la persona y el texto del mensaje salen como marcas, en la frase y en los datos`() {
        val f = limpio("manda a Jimena que llego tarde", a("make_call", "contact" to "Jimena"),
            queria = "escríbele a jimena por WhatsApp que llego tarde", bien = listOf(a("send_message", "to" to "Jimena", "text" to "llego tarde", "app" to "WhatsApp")))
        assertEquals("manda a {persona} que {texto}", f.dicho)
        assertEquals("escríbele a {persona} por WhatsApp que {texto}", f.queria)
        assertEquals(listOf(a("make_call", "contact" to "{persona}")), f.hizo)
        assertEquals(mapOf("to" to "{persona}", "text" to "{texto}", "app" to "WhatsApp"), f.bien.single().datos)
    }

    @Test fun `si el modelo no saco la persona ni el texto, tampoco salen`() {
        val frase = "manda a Jimena Souto que llego tarde por lo de la quimio"
        val f = limpio(frase, a("web_search", "query" to frase))
        for (p in listOf("Jimena", "Souto", "llego", "tarde", "quimio")) { assertFalse(f.dicho, f.dicho.contains(p, true)); assertFalse(f.hizo.toString(), f.hizo.toString().contains(p, true)) }
        assertEquals("manda a {dato} que {dato} por {dato} de la {dato}", f.dicho)
    }

    @Test fun `con el telefono en el dato, el nombre de la frase tampoco sale`() {
        val f = limpio("manda a Juan Pérez que llego tarde", a("send_message", "to" to "600 000 002", "text" to "llego tarde"))
        assertEquals("manda a {dato} que {texto}", f.dicho)
        assertEquals("{persona}", f.hizo.single().datos["to"])
    }

    @Test fun `un nombre con tildes distintas, en diminutivo o a medias no sale`() {
        assertEquals("llama a {dato}", limpio("llama a José Ramón", a("make_call", "contact" to "Jose Ramon")).dicho)
        assertEquals("llama a {dato}", limpio("llama a Carmen", a("make_call", "contact" to "Carmen López")).dicho)
        assertEquals("llama a {persona} {dato} y a {dato}", limpio("llama a Carmen López Vázquez y a Anita", a("make_call", "contact" to "Carmen")).dicho)
    }

    @Test fun `titulos, busquedas, etiquetas, listas y botones solo conservan palabras de orden`() {
        val f = limpio("apunta cita con el oncólogo Varela", a("create_event", "title" to "cita con el oncólogo Dr. Varela"), a("web_search", "query" to "abogado de divorcios en Lugo"),
            a("create_alarm", "label" to "pastilla de papá", "time" to "las 7:30"), a("add_to_list", "item" to "test de embarazo", "list" to "lista de Marta"), a("press", "target" to "Jimena Souto"))
        val todo = f.toString()
        for (p in listOf("oncólogo", "Varela", "abogado", "divorcios", "Lugo", "pastilla", "papá", "embarazo", "Marta", "Jimena", "Souto")) assertFalse("$p en $todo", todo.contains(p, true))
        assertEquals("apunta cita con el {dato}", f.dicho)
        assertEquals("las 7:30", f.hizo[2].datos["time"])
    }

    @Test fun `telefonos, correos, claves y correos dictados no salen`() {
        assertEquals("llama al {numero} y escribe a {correo}", limpio("llama al 600 111 222 y escribe a ana@x.es").dicho)
        assertEquals("mi {dato} es {numero}", limpio("mi pin es 4821").dicho)
        val dictado = limpio("escribe a jimena punto souto arroba gmail punto com").dicho
        for (p in listOf("jimena", "souto", "gmail")) assertFalse(dictado, dictado.contains(p))
    }

    @Test fun `las cantidades cortas, las horas y los ajustes se quedan`() {
        val f = Fallo("cronometra 10 minutos", listOf(a("create_alarm", "time" to "10")), "pon un temporizador de 10 minutos", listOf(a("set_timer", "duration" to "10 minutos")))
        assertEquals(f, Paquete.anonimo(f, conocidas))
        val g = limpio("enciende el wifi", a("toggle", "setting" to "wifi", "state" to "on"))
        assertEquals(a("toggle", "setting" to "wifi", "state" to "on"), g.hizo.single())
    }

    @Test fun `los datos internos de la pantalla no salen y el numero dictado tampoco`() {
        val f = limpio("llama", a("make_call", "contact" to "Jime", "_nombre" to "Jimena Castro", "number" to "600000003"))
        assertEquals(mapOf("contact" to "{persona}", "number" to "{numero}"), f.hizo.single().datos)
    }

    @Test fun `el paquete lleva una linea por fallo y ningun nombre`() {
        val m = Fallo("manda a Jimena que llego tarde", listOf(a("make_call", "contact" to "Jimena")), "", listOf(a("send_message", "to" to "Jimena", "text" to "llego tarde")))
        val t = Paquete.texto(listOf(m, m.copy(dicho = "otra cosa a Jimena")), conocidas, "0.1.0")
        val lineas = t.trim().lines()
        assertEquals(3, lineas.size)
        assertTrue(lineas[0], lineas[0].startsWith("#") && lineas[0].contains("0.1.0") && lineas[0].endsWith("2 fallos"))
        assertTrue(Paquete.texto(listOf(m), conocidas, "0.1.0").lines()[0].endsWith("1 fallo"))
        val o = org.json.JSONObject(lineas[1])
        assertEquals("manda a {persona} que {texto}", o.getString("dicho"))
        assertEquals("{persona}", o.getJSONArray("bien").getJSONArray(0).getJSONObject(1).getString("to"))
        assertFalse(t, t.contains("Jimena", ignoreCase = true))
    }
}
