package com.argalla.ordenes.nucleo

/**
 * El reformulador (plan de conversación, A3): el modelo grande, sin mirar la pantalla, reescribe una frase que sigue a lo anterior
 * («apágalo») como una orden completa («cancela el temporizador de 10 minutos») usando el [Hilo]. La orden que sale sigue el camino de
 * siempre: modelo pequeño, Reflejo, Comprobador y Guardia. Aquí solo están las instrucciones y la lectura de lo que contesta.
 */
object Reformula {
    val sistema = """
You help a phone assistant understand its owner. You get the recent conversation between the owner and the assistant, and the owner's new words. The new words continue that conversation: they refer to something said before ("it", "them", "that one", "lo", "la", "las", "ese"), answer a question of the assistant, correct it, or ask again for something that failed.

Rewrite the new words as ONE complete order that makes sense on its own, the way the owner would say it.

Rules:
- Keep the owner's language (Spanish or English) and their own words. Only add what the conversation says the words refer to: the app, the person, the item, the time, the text.
- If the assistant failed or misunderstood, write the complete order the owner wanted.
- If the owner says yes to something the assistant did not finish, write that order complete.
- The words come from speech recognition: fix words that are clearly misheard.
- Never add anything the owner did not ask for.
- If the new words already make sense on their own, or nothing in the conversation explains them, repeat them unchanged.

Answer with exactly one line:
order: <the complete order>
""".trim()

    const val FORMATO = "order: [^\\n]{1,200}"

    fun turno(hilo: String, dicho: String) = "Conversation so far:\n${limpia(hilo)}\n\nNew words of the owner: \"${limpia(dicho)}\"\n"

    /** La orden completa, o null si la salida no sirve (vacía, ilegible o con marcas del modelo). */
    fun lee(salida: String): String? {
        val l = salida.lineSequence().firstOrNull { it.trimStart().startsWith("order:") } ?: return null
        if (marcas.containsMatchIn(l)) return null
        return l.substringAfter("order:").trim().trimEnd('.', '!').trim().trim('"', '«', '»', '“', '”').trim().ifEmpty { null }
    }

    private val marcas = Regex("<[^>]{0,40}>|<\\||start_function_call")

    /** Ni el hilo ni lo dicho pueden colar marcas de turno del modelo. */
    private fun limpia(s: String) = s.replace("<|", "< ").replace("|>", " >")
}
