package com.argalla.ordenes.memoria

import com.argalla.ordenes.nucleo.Accion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class HabitosTest {
    private val dnd = Accion("toggle", mapOf("setting" to "do_not_disturb", "state" to "on"))
    private val alarma = Accion("create_alarm", mapOf("time" to "a las siete"))
    private val brillo = Accion("brightness", mapOf("direction" to "down"))
    private fun t(dia: Int, h: Int, m: Int) = LocalDateTime.of(2026, 12, dia, h, m)

    @Test fun lasCosasQueSeHacenJuntasDosDiasSonRutina() {
        val h = listOf(Hecho(dnd, t(14, 23, 0)), Hecho(alarma, t(14, 23, 2)), Hecho(brillo, t(14, 23, 5)), Hecho(dnd, t(15, 23, 10)), Hecho(alarma, t(15, 23, 11)), Hecho(brillo, t(15, 23, 12)))
        assertEquals(setOf(dnd, alarma, brillo), Habitos.rutinaPropuesta(h, t(15, 23, 12), emptySet())?.toSet())
    }

    @Test fun unSoloDiaOUnaSolaCosaNoEsRutina() {
        val h = listOf(Hecho(dnd, t(15, 23, 10)), Hecho(alarma, t(15, 23, 11)))
        assertNull(Habitos.rutinaPropuesta(h, t(15, 23, 11), emptySet()))
        val h2 = listOf(Hecho(dnd, t(14, 23, 0)), Hecho(dnd, t(15, 23, 0)))
        assertNull(Habitos.rutinaPropuesta(h2, t(15, 23, 0), emptySet()))
    }

    @Test fun laRechazadaNoSeVuelveAProponer() {
        val h = listOf(Hecho(dnd, t(14, 23, 0)), Hecho(alarma, t(14, 23, 2)), Hecho(dnd, t(15, 23, 10)), Hecho(alarma, t(15, 23, 11)))
        assertNull(Habitos.rutinaPropuesta(h, t(15, 23, 11), setOf(Habitos.firma(listOf(dnd, alarma)))))
    }

    @Test fun sugerenciaTrasTresDiasALaMismaHora() {
        val h = listOf(Hecho(alarma, t(12, 22, 50)), Hecho(alarma, t(13, 23, 5)), Hecho(alarma, t(14, 23, 20)))
        assertEquals(alarma, Habitos.sugerencia(h, t(15, 23, 0), emptySet()))
        assertNull("a otra hora no", Habitos.sugerencia(h, t(15, 9, 0), emptySet()))
        assertNull("si hoy ya se hizo, no", Habitos.sugerencia(h + Hecho(alarma, t(15, 22, 0)), t(15, 23, 0), emptySet()))
        assertNull("si hoy ya se dijo que no, no", Habitos.sugerencia(h, t(15, 23, 0), setOf(Habitos.firma(alarma))))
        assertNull("con dos días no basta", Habitos.sugerencia(h.drop(1), t(15, 23, 0), emptySet()))
    }

    @Test fun laMemoriaGuardaHistorialYRutinas() {
        var ahora = 1_000L
        val m = Memoria(CofreDePrueba()) { ahora }
        m.anotaHecho(dnd); ahora += 1000; m.anotaHecho(Accion("send_message", mapOf("to" to "x")))
        assertEquals(listOf(dnd), m.historial().map { it.accion })
        m.guardaRutina("Buenas noches", listOf(dnd, alarma), "x")
        assertEquals(listOf(dnd, alarma), m.rutina("buenas noches"))
        assertEquals(setOf(Habitos.firma(listOf(dnd, alarma))), m.rutinasVistas())
        assertEquals(listOf(Clase.RUTINA), m.lista().map { it.clase })
    }
}
