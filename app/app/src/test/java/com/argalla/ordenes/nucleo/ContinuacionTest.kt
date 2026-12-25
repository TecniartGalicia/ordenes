package com.argalla.ordenes.nucleo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las frases con asterisco en el plan son de la prueba del dueño en el S25 (23-12). */
class ContinuacionTest {
    @Test fun `frases que siguen a la anterior`() {
        listOf(
            // del 23-12
            "ábrelas", "apágalo", "sí", "me refiero que abras la cuenta que acaba en 12-34", "el contacto es Jime", "abre la que acaban 12 34",
            // pronombre pegado
            "bórralo", "mándaselo", "léemelo", "contéstale que sí", "cancélalo", "ponla más alta", "llámala", "llámale", "dile que llego tarde",
            // inglés
            "turn it off", "open them", "cancel that", "do it again", "send it",
            // remiten a lo anterior
            "vale", "no", "y ahora a Pedro", "y también a Lucía", "otra vez", "lo mismo pero mañana", "mejor a las ocho", "I mean the other one",
            "quiero decir el de ayer", "pero en WhatsApp",
            "lee el de Pedro", "borra las de ayer",
        ).forEach { assertTrue(it, Continuacion.es(it)) }
    }

    @Test fun `ordenes que se entienden solas`() {
        listOf(
            "pon temporizador de 5 minutos", "abre Instagram", "hola", "cuánta batería tengo", "añade leche a la lista",
            "abre WhatsApp y dime cuál es el último mensaje", "escríbele a Pedro vilas este eres tú", "resume el texto de la pantalla",
            "ábrelo, el cronómetro", "dile a Pedro que llego tarde", "dale al botón de aceptar", "pon la radio", "apaga la linterna",
            "elimina el temporizador", "llama a mamá", "what time is it", "turn off the wifi", "open the clock", "ahora pon música",
            "manda un SMS", "qué versión de Android tengo",
            // revisión final: el «le» con su objeto detrás y «lo que…» son órdenes completas
            "súbele el volumen", "bájale el brillo", "ponle música", "dale like", "dime lo que tengo hoy", "apunta lo que te digo",
        ).forEach { assertFalse(it, Continuacion.es(it)) }
    }
}
