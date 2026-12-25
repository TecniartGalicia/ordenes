package com.argalla.ordenes.nucleo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuionAhoraTest {
    @Test fun cadaTurnoLlevaLaFechaSiElTelefonoLaDa() {
        val v = Vista("Tasks", emptyList())
        assertTrue(Guion.turno("tareas de mañana", emptyList(), v, 1, 12, "Thursday 26 October 2023, 15:34").contains("Now: Thursday 26 October 2023, 15:34\n"))
        assertTrue(Guion.turnoInicio("tareas de mañana", emptyList(), "Thursday 26 October 2023, 15:34").contains("Now: Thursday"))
        assertFalse(Guion.turno("hola", emptyList(), v).contains("Now:"))
    }

    @Test fun elTurnoLlevaLoHabladoAntes() {
        val v = Vista("Reloj", emptyList())
        val hilo = "owner: pon un temporizador de 10 minutos\nassistant: Temporizador de 10 minutos."
        assertTrue(Guion.turno("cancela el temporizador", emptyList(), v, hilo = hilo).contains("Earlier in this conversation:\n$hilo\n"))
        assertTrue(Guion.turnoInicio("cancela el temporizador", emptyList(), hilo = hilo).contains("Earlier in this conversation:\n$hilo\n"))
        assertFalse(Guion.turno("hola", emptyList(), v).contains("Earlier"))
    }

    @Test fun lasAppsVanSoloEnElTurnoQueLasNecesita() {
        // con ~200 apps, repetirlas en las instrucciones de cada paso era leer de más
        assertFalse(Guion.sistema(Idioma.ES).contains("Installed apps:"))
        assertTrue(Guion.turnoInicio("hola", emptyList(), apps = listOf("Reloj", "Gmail")).contains("Installed apps: Reloj, Gmail"))
        assertTrue(Guion.turno("hola", emptyList(), Vista("Reloj", emptyList()), apps = listOf("Reloj")).contains("Installed apps: Reloj"))
        assertFalse(Guion.turno("hola", emptyList(), Vista("Reloj", emptyList())).contains("Installed apps:"))
    }
}
