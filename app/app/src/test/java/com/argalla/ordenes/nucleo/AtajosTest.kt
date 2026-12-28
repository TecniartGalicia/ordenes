package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AtajosTest {
    private fun t(setting: String, state: String) = listOf(Accion("toggle", mapOf("setting" to setting, "state" to state)))
    private fun info(what: String) = listOf(Accion("phone_info", mapOf("what" to what)))

    @Test fun `interruptores por su nombre corriente`() {
        // 23-12: «apaga el Internet» acabó en una búsqueda en internet
        assertEquals(t("mobile_data", "off"), Atajos.de("apaga el Internet"))
        assertEquals(t("mobile_data", "off"), Atajos.de("desactiva los datos móviles"))
        assertEquals(t("mobile_data", "on"), Atajos.de("enciende los datos"))
        assertEquals(t("wifi", "on"), Atajos.de("enciende el wifi"))
        assertEquals(t("wifi", "off"), Atajos.de("quita el wi-fi"))
        assertEquals(t("bluetooth", "on"), Atajos.de("activa el bluetooth"))
        assertEquals(t("airplane_mode", "on"), Atajos.de("pon el modo avión"))
        assertEquals(t("airplane_mode", "off"), Atajos.de("quita el modo avión"))
        assertEquals(t("location", "on"), Atajos.de("activa la ubicación"))
        assertEquals(t("do_not_disturb", "on"), Atajos.de("activa no molestar"))
        assertEquals(t("mobile_data", "off"), Atajos.de("turn off the internet"))
        assertEquals(t("wifi", "on"), Atajos.de("turn on wifi"))
    }

    @Test fun `datos del telefono`() {
        assertEquals(info("android"), Atajos.de("qué versión de Android tengo"))
        assertEquals(info("android"), Atajos.de("¿Qué Android tengo?"))
        assertEquals(info("android"), Atajos.de("what android version do I have"))
        assertEquals(info("model"), Atajos.de("qué móvil tengo"))
        assertEquals(info("model"), Atajos.de("cuál es el modelo de mi teléfono"))
        assertEquals(info("storage"), Atajos.de("cuánto espacio me queda"))
        assertEquals(info("storage"), Atajos.de("how much storage is left"))
    }

    private fun lista(que: String, item: String, lista: String?) = listOf(Accion(que, listOfNotNull("item" to item, lista?.let { "list" to it }).toMap()))

    @Test fun `sacar y sumar cosas de una lista`() {
        // 27-12, v7: «saca pan de mi lista» lo añadía y «súmale huevos a la lista» solo la enseñaba
        assertEquals(lista("remove_from_list", "leche", "compra"), Atajos.de("saca leche de mi lista de la compra"))
        assertEquals(lista("remove_from_list", "pan", null), Atajos.de("Saca pan de mi lista."))
        assertEquals(lista("remove_from_list", "plátanos", "compra"), Atajos.de("oye, sácame los plátanos de la lista de la compra, por favor"))
        assertEquals(lista("add_to_list", "huevos", "compra"), Atajos.de("súmale huevos a la lista de la compra"))
        assertEquals(lista("add_to_list", "papel de cocina", null), Atajos.de("suma papel de cocina a mi lista"))
        // revisión: la voz no pone comas, y la cortesía no es parte del nombre de la lista
        assertEquals(lista("add_to_list", "huevos", "compra"), Atajos.de("súmale huevos a la lista de la compra por favor"))
        assertEquals(lista("remove_from_list", "leche", "compra"), Atajos.de("por favor saca leche de la lista de la compra gracias"))
        assertEquals(lista("remove_from_list", "pan", null), Atajos.de("saca el pan de mi lista porfa"))
        assertEquals(lista("remove_from_list", "melón", null), Atajos.de("saca un melón de mi lista"))
        assertEquals(lista("add_to_list", "un melón", null), Atajos.de("súmale un melón a mi lista"))
    }

    @Test fun `lo que parece de listas y no lo es va al modelo`() {
        listOf("saca una foto de la lista de la compra", "saca una captura de mi lista", "saca a Juan de mi lista de contactos", "saca esa canción de la lista de reproducción",
            "saca leche de mi lista y luego llama a Ana", "saca leche y pan de mi lista", "súmale huevos a la lista y pon un temporizador", "suma los precios de mi lista",
            "no saques pan de mi lista", "saca la lista de la compra", "sácala de mi lista", "saca eso de mi lista", "saca todo de mi lista",
            "súmale también huevos a la lista", "súmale por favor huevos a la lista", "súmale más leche a mi lista", "súmale huevos a la lista de la compra para mañana",
            "súmale huevos a la lista de la compra también", "súmale Despacito a la lista de Spotify", "súmale Ana a la lista de distribución").forEach { assertNull(it, Atajos.de(it)) }
    }

    @Test fun `lo demas no es un atajo`() {
        listOf("pon una alarma a las siete", "enciende la tele", "apaga la luz del salón", "busca en internet recetas de pulpo", "abre ajustes de wifi y dime la contraseña",
            "manda por wifi la foto", "qué versión de WhatsApp tengo",
            // revisión final: no son del teléfono
            "¿tengo algún espacio libre mañana?", "qué teléfono tengo apuntado de Pedro", "qué android me compro").forEach { assertNull(it, Atajos.de(it)) }
    }
}
