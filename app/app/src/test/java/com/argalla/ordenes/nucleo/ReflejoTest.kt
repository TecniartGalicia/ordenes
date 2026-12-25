package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** El Reflejo con su vocabulario de verdad (el mismo fichero que va en la app). Las frases son de pruebas reales. */
class ReflejoTest {
    private val r = Reflejo.lee(File("src/main/assets/reflejo.json").readText())

    private fun a(n: String, vararg d: Pair<String, String>) = Accion(n, mapOf(*d))
    private fun suya(orden: String, vararg acc: Accion) = assertEquals(orden, Reflejo.Decision.Suya, r.decide(orden, acc.toList()))
    private fun cabeza(orden: String, vararg acc: Accion) = assertTrue(orden, r.decide(orden, acc.toList()) is Reflejo.Decision.Cabeza)

    @Test fun `ordenes directas se quedan en el modelo pequeño`() {
        suya("pon una alarma a las siete", a("create_alarm", "time" to "a las siete"))
        suya("manda un whatsapp a Lucía diciendo que llego tarde", a("send_message", "to" to "Lucía", "text" to "llego tarde", "app" to "whatsapp"))
        suya("¿cuánta batería me queda?", a("show_battery"))
        suya("Turn wifi off.", a("toggle", "setting" to "wifi", "state" to "off"))
        suya("enciende la linterna", a("toggle", "setting" to "flashlight", "state" to "on"))
        suya("busca en internet cómo hacer pulpo a feira", a("web_search", "query" to "cómo hacer pulpo a feira"))
        suya("set an alarm for 7 am", a("create_alarm", "time" to "7 am"))
        suya("añade leche a la lista de la compra", a("add_to_list", "item" to "leche", "list" to "la compra"))
    }

    @Test fun `lo que se refiere a algo de la pantalla o pide algo dentro del reloj va al agente`() {
        // vistos en el examen del 19-12
        cabeza("Run the stopwatch.", a("open_app", "app" to "stopwatch"))
        // la v6 se inventa el nombre: «stop the stopwatch»
        cabeza("Run the stopwatch", a("open_app", "app" to "stop the stopwatch"))
        cabeza("Resend the message I just sent to Noa Mohammed in Simple SMS Messenger", a("send_message", "to" to "Noa Mohammed", "app" to "Simple SMS Messenger"))
        // examen del 20-12: la v6 puso «most recent» como destinatario
        cabeza("Reply to the most recent text message using Simple SMS Messenger with message: A quick brown fox.", a("send_message", "to" to "most recent", "text" to "A quick brown fox", "app" to "Simple SMS Messenger"))
        cabeza("contesta al último mensaje: ya voy", a("send_message", "to" to "el último", "text" to "ya voy"))
        suya("Play the previous track", a("media_control", "action" to "previous"))
        suya("pon la canción anterior", a("media_control", "action" to "previous"))
        suya("manda un mensaje a Lucía: llego tarde", a("send_message", "to" to "Lucía", "text" to "llego tarde"))
        cabeza("envía esto a Carlos", a("send_message", "to" to "Carlos"))
        // abrir a secas sigue siendo suyo, también con verbos raros
        suya("abre el cronómetro", a("open_app", "app" to "cronómetro"))
        suya("ve al reloj", a("open_app", "app" to "reloj"))
        suya("ábrelo, el cronómetro", a("open_app", "app" to "cronómetro"))
        suya("open the clock", a("open_app", "app" to "clock"))
        cabeza("resend it to Noa", a("send_message", "to" to "Noa"))
        suya("métete en chrome", a("open_app", "app" to "chrome"))
        // con los datos completos «esto» no cambia nada
        suya("manda esto a Lucía: llego tarde", a("send_message", "to" to "Lucía", "text" to "llego tarde"))
    }

    @Test fun `charla y lo que no entiende van al agente`() {
        cabeza("hola", a("chat"))
        cabeza("a ver")
        cabeza("¿ves lo que tengo abierto?", a("read_screen"))
    }

    @Test fun `preguntas que no son de consultar van al agente`() {
        // visto en el examen: lo tomó por «responder un mensaje»
        cabeza("Is the note titled 'To-Do List' in the Joplin app marked as a todo item? Respond with either 'True' if it is a todo or 'False' if not.",
            a("reply", "text" to "True' if it is a todo"))
        cabeza("What is my next upcoming event in Simple Calendar Pro? Answer with the title only.", a("create_event", "title" to "upcoming event"))
    }

    @Test fun `lo que hay que leer en internet va al agente`() {
        // visto en el S25: abría una búsqueda en vez de leer el periódico
        cabeza("busca lo último de El País", a("web_search", "query" to "lo último de El País"))
    }

    @Test fun `si sobra media orden va al agente`() {
        cabeza("busca si en mi cuenta de Instagram me sigue Marta López", a("open_app", "app" to "Instagram"))
        cabeza("Delete the following expenses from pro expense: Rental Income.", a("open_app", "app" to "pro expense"))
    }

    @Test fun `quitar algo del reloj va al agente`() {
        // 23-12: «elimina el temporizador» abrió la cámara (temporizador de la foto) y «cancela el temporizador» no hizo nada
        cabeza("elimina el temporizador", a("take_photo"))
        cabeza("cancela el temporizador", a("cancel"))
        cabeza("para la alarma", a("media_control", "action" to "pause"))
        cabeza("stop the timer", a("cancel"))
        suya("cancela la alarma de las siete", a("cancel_alarm", "time" to "las siete"))
        // «para» de «para estudiar» no es parar nada (examen)
        suya("hazme una cuenta atrás de doce minutos para estudiar", a("set_timer", "duration" to "doce minutos"))
        cabeza("para el temporizador", a("cancel"))
    }

    @Test fun `sin la palabra de la accion va al agente`() {
        // 23-12: «apágalo» bloqueó la pantalla
        cabeza("apágalo", a("lock_screen"))
        cabeza("apaga el internet", a("web_search"))
        suya("haz una foto", a("take_photo"))
        suya("hazme un selfie", a("take_photo", "camera" to "front"))
        suya("graba un vídeo", a("record_video"))
        suya("bloquea la pantalla", a("lock_screen"))
        suya("haz una captura de pantalla", a("take_screenshot"))
        suya("cancela", a("cancel"))
        suya("olvídalo", a("cancel"))
        suya("take a picture", a("take_photo"))
    }
}
