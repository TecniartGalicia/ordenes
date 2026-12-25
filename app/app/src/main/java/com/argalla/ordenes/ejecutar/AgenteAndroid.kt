package com.argalla.ordenes.ejecutar

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.argalla.ordenes.App
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Idioma
import com.argalla.ordenes.pantalla.ServicioPantalla
import com.argalla.ordenes.pantalla.Tarjeta

/** La tarjeta de la última tarea: al empezar otra se quita (si no, la anterior se quedaba 15 s encima de la nueva). */
private var tarjetaActual: Tarjeta? = null

/** Solo para el examen: la tarjeta de la tarea en curso, para saber qué espera y contestarle. */
fun tarjetaEnUso(): Tarjeta? = tarjetaActual

/** El agente de verdad: la pantalla por accesibilidad, el modelo de LiteRT-LM y la tarjeta flotante. */
fun agenteAndroid(app: App, ejecutor: Ejecutor, memoria: () -> com.argalla.ordenes.memoria.Memoria): Agente = Agente(
    pantalla = { ServicioPantalla.activo },
    cerebro = app.motorAgente,
    telefono = TelefonoAndroid(app, ejecutor),
    memoria = memoria,
    interlocutor = { parar -> tarjetaActual?.quita(); Tarjeta(ServicioPantalla.activo ?: throw SinPermisoPantalla(), app.textos, parar).also { tarjetaActual = it } },
    textos = { id, a -> app.textos.getString(id, *a) },
    // lo de una app reservada lo sustituye el registro; a logcat va lo mismo que al registro
    apunta = { t, reservado ->
        if (app.depurable) (if (reservado) com.argalla.ordenes.auditoria.Registro.RESERVADO else t).lines().forEach { android.util.Log.d("Agente", it) }
        app.registro.apunta("AGENTE", t, reservado)
    },
    grabaTurnos = app.depurable,
)

private class TelefonoAndroid(private val app: App, private val ejecutor: Ejecutor) : Telefono {
    override fun apps() = ejecutor.nombresDeApps()

    override suspend fun abre(app: String): Boolean =
        buscadorDeAjustes(app) || ejecutor.ejecuta(Accion("open_app", mapOf("app" to app)), "") is Resultado.Hecho

    override val ramMb: Long
        get() = ActivityManager.MemoryInfo().also { (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.totalMem / (1024 * 1024)

    override fun idioma() = if (app.textos.resources.configuration.locales[0].language == "es") Idioma.ES else Idioma.EN

    override fun ahora(): String = java.text.SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", java.util.Locale.ENGLISH).format(java.util.Date())

    /** Ajustes se abre por su buscador: dar vueltas por los menús es donde más se pierde el modelo. */
    private fun buscadorDeAjustes(nombre: String): Boolean {
        if (!Regex("(?i)^(ajustes|configuraci[oó]n|settings)$").matches(nombre.trim())) return false
        val i = Intent(Settings.ACTION_APP_SEARCH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (i.resolveActivity(app.packageManager) == null) return false
        return runCatching { app.startActivity(i) }.isSuccess
    }
}
