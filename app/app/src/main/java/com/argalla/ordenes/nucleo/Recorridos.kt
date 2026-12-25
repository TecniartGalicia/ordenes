package com.argalla.ordenes.nucleo

import com.argalla.ordenes.memoria.PasoGuardado

/**
 * Cómo se guarda un paso del agente y cómo se vuelve a encontrar lo que tocó.
 * Siempre por rótulo (texto, pista o identificador), nunca por número ni coordenadas (ADR 0003).
 */
object Recorridos {
    /** El paso dado sobre esta vista, listo para guardar; null si no hay forma de volver a encontrarlo. */
    fun guarda(v: Vista, p: Paso): PasoGuardado? = when (p) {
        is Paso.Abre -> PasoGuardado("abre", texto = p.app)
        is Paso.Pulsa -> conElemento("pulsa", v, p.n)
        is Paso.Mantiene -> conElemento("mantiene", v, p.n)
        is Paso.Deja -> conElemento(if (p.puesto) "enciende" else "apaga", v, p.n)
        is Paso.Escribe -> conElemento("escribe", v, p.n)?.copy(texto = p.texto)
        Paso.Baja -> PasoGuardado("baja", v.app)
        Paso.Sube -> PasoGuardado("sube", v.app)
        Paso.Atras -> PasoGuardado("atras", v.app)
        Paso.Intro -> PasoGuardado("intro", v.app)
        Paso.Espera -> PasoGuardado("espera", v.app)
        else -> null
    }

    private fun conElemento(que: String, v: Vista, n: Int): PasoGuardado? {
        val e = v.elemento(n) ?: return null
        val rotulo = if (e.tipo == "field") e.pista else e.texto
        if (rotulo.isEmpty() && e.id.isEmpty()) return null
        return PasoGuardado(que, v.app, e.tipo, rotulo, e.id)
    }

    /** Lo que tocó este paso en la pantalla de ahora, si está. */
    fun busca(v: Vista, g: PasoGuardado): Elemento? {
        if (g.app.isNotEmpty() && v.app != g.app) return null
        return v.elementos.firstOrNull { e ->
            e.n > 0 && e.tipo == g.tipo && when {
                e.tipo == "field" -> (g.id.isNotEmpty() && e.id == g.id) || (g.rotulo.isNotEmpty() && e.pista == g.rotulo)
                g.rotulo.isNotEmpty() -> e.texto == g.rotulo
                else -> e.texto.isEmpty() && e.id == g.id
            }
        }
    }

    /** El paso que hay que dar de nuevo, con el número que tiene ahora lo que se tocó. */
    fun paso(g: PasoGuardado, e: Elemento?): Paso? = when (g.que) {
        "abre" -> Paso.Abre(g.texto)
        "pulsa" -> e?.let { Paso.Pulsa(it.n) }
        "mantiene" -> e?.let { Paso.Mantiene(it.n) }
        "enciende" -> e?.let { Paso.Deja(it.n, true) }
        "apaga" -> e?.let { Paso.Deja(it.n, false) }
        "escribe" -> e?.let { Paso.Escribe(it.n, g.texto) }
        "baja" -> Paso.Baja
        "sube" -> Paso.Sube
        "atras" -> Paso.Atras
        "intro" -> Paso.Intro
        "espera" -> Paso.Espera
        else -> null
    }

    /** Los pasos que necesitan encontrar algo en la pantalla antes de darse. */
    fun necesitaElemento(g: PasoGuardado) = g.que in setOf("pulsa", "mantiene", "enciende", "apaga", "escribe")
}
