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

    @Test fun `lo demas no es un atajo`() {
        listOf("pon una alarma a las siete", "enciende la tele", "apaga la luz del salón", "busca en internet recetas de pulpo", "abre ajustes de wifi y dime la contraseña",
            "manda por wifi la foto", "qué versión de WhatsApp tengo",
            // revisión final: no son del teléfono
            "¿tengo algún espacio libre mañana?", "qué teléfono tengo apuntado de Pedro", "qué android me compro").forEach { assertNull(it, Atajos.de(it)) }
    }
}
