package com.argalla.ordenes.nucleo

/** Un aviso de la barra: de qué app, de quién y qué pone. */
data class AvisoLeido(val app: String, val quien: String, val texto: String)

/** Los avisos contados como lo haría una persona (plan de conversación, E3): cuántos hay y de qué apps, y luego lo que dicen. */
object Avisos {
    private const val LEIDOS = 5

    fun cuenta(l: List<AvisoLeido>, idioma: Idioma): String {
        if (l.isEmpty()) return ""
        val es = idioma == Idioma.ES
        val apps = l.groupBy { it.app }
        val unaPersona = l.map { quien(it) }.distinct().singleOrNull()?.takeIf { it.isNotEmpty() && apps.size == 1 }
        val n = l.size
        if (n == 1) return (if (es) "Tienes un aviso de " else "You have one notification from ") + l[0].app + ". " + dice(l[0].texto.let { t -> listOf(quien(l[0]) to listOf(t)) })
        val cabeza = (if (es) "Tienes $n avisos" else "You have $n notifications") +
            if (apps.size == 1) (if (es) " de " else " from ") + l[0].app
            else ": " + junta(apps.map { (a, x) -> if (es) "${x.size} de $a" else "${x.size} from $a" }, es)
        val leidos = l.take(LEIDOS)
        val cuerpo = if (unaPersona != null) (if (es) (if (n == 2) ", los dos de " else ", todos de ") else if (n == 2) ", both from " else ", all from ") + unaPersona + ": " + leidos.joinToString("; ") { it.texto }
        else ". " + leidos.groupBy { it.app }.map { (a, x) -> (if (apps.size == 1) "" else "$a: ") + dice(x.groupBy { quien(it) }.map { (q, y) -> q to y.map { it.texto } }) }.joinToString(". ")
        val quedan = n - leidos.size
        return cabeza + cuerpo + if (quedan > 0) (if (es) ". Y $quedan más." else ". And $quedan more.") else ""
    }

    private fun quien(a: AvisoLeido) = a.quien.trim().takeIf { it.isNotEmpty() && !it.equals(a.app, ignoreCase = true) }.orEmpty()
    private fun dice(l: List<Pair<String, List<String>>>) = l.joinToString("; ") { (q, t) -> (if (q.isEmpty()) "" else "$q: ") + t.joinToString("; ") }
    private fun junta(l: List<String>, es: Boolean) = if (l.size < 2) l.joinToString() else l.dropLast(1).joinToString(", ") + (if (es) " y " else " and ") + l.last()
}
