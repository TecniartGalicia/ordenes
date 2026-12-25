package com.argalla.ordenes.nucleo

/**
 * Lo hablado en los últimos minutos: qué dijo el dueño, qué hizo la app y qué contestó. Es lo que deja entender «apágalo» o
 * «ábrelas» (plan de conversación, A1). Vive solo en memoria; caduca entero cuando se dejan pasar [caducaMs] sin hablar, para que
 * una charla viva no pierda su principio a medias.
 */
class Hilo(private val caducaMs: Long = 300_000, private val tope: Int = 16) {
    /** [reservado]: viene de una app reservada; quien lo use no debe apuntarlo en ningún sitio. */
    private class Linea(val texto: String, val momento: Long, val reservado: Boolean)

    private val lineas = ArrayDeque<Linea>()
    private var ultimaApp = ""

    fun dueno(texto: String, app: String, ahora: Long, reservado: Boolean = false) {
        val enApp = if (app.isNotEmpty() && app != ultimaApp) "[in $app] " else ""
        ultimaApp = app
        pon(enApp + "owner: " + corta(texto), ahora, reservado)
    }

    fun asistente(texto: String, ahora: Long, reservado: Boolean = false) = pon("assistant: " + corta(texto), ahora, reservado)

    fun hizo(texto: String, ahora: Long, reservado: Boolean = false) = pon("did: " + corta(texto), ahora, reservado)

    /** Algo de lo hablado (sin caducar) era de una app reservada. */
    fun reservado(ahora: Long): Boolean { caduca(ahora); return lineas.any { it.reservado } }

    /** Lo hablado que no ha caducado, una línea por cosa. Vacío si no hay nada. */
    fun comoTexto(ahora: Long): String { caduca(ahora); return lineas.joinToString("\n") { it.texto } }

    fun hay(ahora: Long): Boolean { caduca(ahora); return lineas.isNotEmpty() }

    fun olvida() { lineas.clear(); ultimaApp = "" }

    private fun pon(texto: String, ahora: Long, reservado: Boolean) {
        caduca(ahora)
        lineas.addLast(Linea(texto, ahora, reservado))
        while (lineas.size > tope) lineas.removeFirst()
    }

    private fun caduca(ahora: Long) { lineas.lastOrNull()?.let { if (ahora - it.momento > caducaMs) olvida() } }

    private fun corta(t: String) = t.replace('\n', ' ').trim().take(200)
}
