package com.argalla.ordenes.memoria

import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Comprobador
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/** Una acción hecha y cuándo. */
data class Hecho(val accion: Accion, val cuando: LocalDateTime, val texto: String = "")

/**
 * Costumbres a partir de lo que se ha hecho: rutinas (cosas que se hacen juntas) y sugerencias
 * (lo que se suele hacer a esta hora). Lógica pura; solo propone, nunca hace nada por su cuenta.
 */
object Habitos {
    /** Lo que tiene sentido repetir. Nada que vaya a otra persona ni nada del agente. */
    val repetibles = setOf("toggle", "create_alarm", "set_timer", "volume", "brightness", "play_media", "media_control", "open_app", "show_weather", "show_calendar", "show_list")

    /** Dos acciones son la misma si coinciden nombre y datos (en forma llana). */
    fun firma(a: Accion) = a.nombre + ":" + a.datos.toSortedMap().entries.joinToString(",") { "${it.key}=${Comprobador.llano(it.value)}" }
    fun firma(l: Collection<Accion>) = l.map(::firma).sorted().joinToString("|")

    private const val JUNTAS_MIN = 15L

    /** Lo hecho en los últimos 15 minutos que acaba con [ahora], sin repetidos. */
    private fun tanda(h: List<Hecho>, hasta: LocalDateTime): List<Accion> =
        h.filter { !it.cuando.isAfter(hasta) && Duration.between(it.cuando, hasta).toMinutes() <= JUNTAS_MIN }.map { it.accion }.distinctBy(::firma)

    /**
     * Si lo que se acaba de hacer junto (2 o más cosas en 15 minutos) ya se hizo igual otro día, es una rutina en potencia.
     * [yaVistas]: firmas de rutinas guardadas o rechazadas, que no se vuelven a proponer.
     */
    fun rutinaPropuesta(h: List<Hecho>, ahora: LocalDateTime, yaVistas: Set<String>): List<Accion>? {
        val hoy = tanda(h, ahora)
        if (hoy.size < 2) return null
        val f = firma(hoy)
        if (f in yaVistas) return null
        val otrosDias = h.filter { it.cuando.toLocalDate() != ahora.toLocalDate() }
        val repetida = otrosDias.any { x -> x.accion.let(::firma) in f.split('|') && firma(tanda(otrosDias, x.cuando).filter { firma(it) in f.split('|') }) == f }
        return if (repetida) hoy else null
    }

    /**
     * Algo que se ha hecho a esta hora (±30 min) en 3 días distintos y que hoy todavía no se ha hecho.
     * [rechazadasHoy]: firmas que el usuario ya ha dicho que hoy no.
     */
    fun sugerencia(h: List<Hecho>, ahora: LocalDateTime, rechazadasHoy: Set<String>): Accion? {
        val minuto = ahora.hour * 60 + ahora.minute
        fun cerca(t: LocalDateTime) = Math.abs(t.hour * 60 + t.minute - minuto).let { minOf(it, 1440 - it) } <= 30
        val hoy = h.filter { it.cuando.toLocalDate() == ahora.toLocalDate() }.map { firma(it.accion) }.toSet()
        return h.filter { it.cuando.toLocalDate() != ahora.toLocalDate() && cerca(it.cuando) }
            .groupBy { firma(it.accion) }
            .filter { (f, l) -> f !in hoy && f !in rechazadasHoy && l.map { it.cuando.toLocalDate() }.distinct().size >= 3 }
            .maxByOrNull { it.value.size }?.value?.last()?.accion
    }

    fun deMilis(ms: Long): LocalDateTime = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(ms), ZoneId.systemDefault())
}
