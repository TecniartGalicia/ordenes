package com.argalla.ordenes.auditoria

import android.content.Context
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * Registro para auditar en las pruebas: todo lo que se pide, lo que entiende el modelo, lo que se pregunta,
 * lo que hace y lo que ve y decide el agente. Un fichero de texto por día dentro de la app
 * (`files/registro/`), que se lee en la app y se baja por cable.
 *
 * Guarda contenido de otras apps: está pensado para probar. [deFabrica]: si viene encendido cuando nadie lo ha tocado
 * (lo decide `Pruebas.registroDeFabrica`: solo la versión de pruebas del dueño, o con la llave de pruebas puesta).
 */
class Registro(private val ctx: Context, deFabrica: () -> Boolean = { false }) {
    private val deFabrica by lazy(deFabrica)
    private val hilo = Executors.newSingleThreadExecutor()
    private val prefs = ctx.getSharedPreferences("registro", Context.MODE_PRIVATE)
    private val hora = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    var activo: Boolean
        get() = prefs.getBoolean("activo", deFabrica)
        set(v) { prefs.edit().putBoolean("activo", v).apply() }

    /** Dentro de la app. Se baja por cable con `adb exec-out run-as com.argalla.ordenes cat files/registro/…` (versiones depurables). */
    val carpeta: File by lazy { File(ctx.filesDir, "registro").apply { mkdirs() } }

    /**
     * Antes el registro estaba en la carpeta compartida (`Android/data/…/files/registro`), que en Android 9 y 10 podían leer otras
     * apps. Lo que quede allí se trae adentro al arrancar, esté el registro encendido o no; un fichero solo se borra de fuera si se
     * copió bien.
     */
    fun mudaLoViejo() = hilo.execute {
        runCatching {
            val vieja = ctx.getExternalFilesDir(null)?.let { File(it, "registro") }?.takeIf { it.isDirectory } ?: return@runCatching
            vieja.listFiles()?.forEach { f ->
                val copiado = runCatching { f.inputStream().use { de -> java.io.FileOutputStream(File(carpeta, f.name), true).use { a -> de.copyTo(a) } } }.isSuccess
                if (copiado) f.delete()
            }
            vieja.delete()
        }
    }
    private fun hoy() = File(carpeta, "registro-${LocalDate.now()}.txt")

    /**
     * Apunta una línea (o varias) con su hora y su tipo: PIDE, MODELO, HACE, AGENTE…
     * [reservado]: el texto sale de una app reservada (banco, pagos, contraseñas; lo decide `Guardia.esReservada` al leer la
     * pantalla): no se apunta, y en su lugar va [enPublico]. Es el único sitio donde se aplica esa regla para lo que dice la app.
     */
    fun apunta(tipo: String, texto: String, reservado: Boolean = false, enPublico: String = RESERVADO) {
        if (!activo) return
        // ni lo de una app reservada ni un código de un solo uso leído en un mensaje quedan escritos
        @Suppress("NAME_SHADOWING") val texto = if (reservado) enPublico else com.argalla.ordenes.nucleo.Guardia.sinCodigos(texto)
        val t = LocalTime.now().format(hora)
        hilo.execute {
            runCatching {
                val f = hoy()
                f.appendText(texto.lines().joinToString("\n") { "$t [$tipo] $it" } + "\n")
                limpia()
            }
        }
    }

    /** Lo de hoy, las últimas [lineas]. */
    fun lee(lineas: Int = 800): String = runCatching { hoy().takeIf { it.exists() }?.readLines()?.takeLast(lineas)?.joinToString("\n") }.getOrNull().orEmpty()

    fun borra() { hilo.execute { carpeta.listFiles()?.forEach { it.delete() } } }

    private var limpiado = ""
    /** Se quedan los 14 últimos días. */
    private fun limpia() {
        val d = LocalDate.now().toString()
        if (limpiado == d) return
        limpiado = d
        val corte = LocalDate.now().minusDays(14).toString()
        carpeta.listFiles()?.filter { it.name.removePrefix("registro-").removeSuffix(".txt") < corte }?.forEach { it.delete() }
    }

    companion object {
        const val RESERVADO = "(sobre una app reservada: no se guarda)"
    }
}
