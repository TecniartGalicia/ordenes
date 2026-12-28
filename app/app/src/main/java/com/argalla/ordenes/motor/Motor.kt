package com.argalla.ordenes.motor

import android.content.Context
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Lector
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SessionConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/** Ejecuta el modelo dentro del teléfono. Una sola orden a la vez. */
class Motor(private val ctx: Context) {
    private val cerrojo = Mutex()
    private var engine: Engine? = null

    val fichero: File get() = File(ctx.filesDir, "modelo.litertlm")

    /** Para probar sin copiarlo a mano: adb push … /sdcard/Android/data/com.argalla.ordenes/files/modelo.litertlm */
    private val fuera: File? get() = ctx.getExternalFilesDir(null)?.let { File(it, "modelo.litertlm") }?.takeIf { (ctx.applicationContext as com.argalla.ordenes.App).fueraVale }

    suspend fun prepara(): Boolean = withContext(Dispatchers.IO) {
        cerrojo.withLock {
            if (engine != null) return@withLock true
            instalaDesdeApk()
            val f = fuera?.takeIf { it.exists() } ?: fichero
            if (!f.exists()) return@withLock false
            val e = Engine(EngineConfig(modelPath = f.path, backend = Backend.CPU(), maxNumTokens = 512, cacheDir = ctx.cacheDir.path))
            e.initialize()
            engine = e
            true
        }
    }

    /**
     * Copia el modelo de la APK si falta o si la app se ha actualizado desde la última copia:
     * dos versiones del modelo pesan lo mismo, así que el tamaño no sirve para distinguirlas.
     */
    private fun instalaDesdeApk() {
        if ("modelo.litertlm" !in ctx.assets.list("").orEmpty()) return
        val p = ctx.getSharedPreferences("motor", Context.MODE_PRIVATE)
        val apk = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
        if (fichero.exists() && p.getLong("copiado_de", 0) == apk) return
        ctx.assets.open("modelo.litertlm").use(::instala)
        p.edit().putLong("copiado_de", apk).apply()
    }

    fun instala(origen: InputStream) {
        val tmp = File(ctx.filesDir, "modelo.tmp")
        tmp.outputStream().use { origen.copyTo(it, 1 shl 20) }
        check(tmp.renameTo(fichero)) { "No se pudo guardar el modelo" }
        // La caché del motor lleva la fecha del modelo en el nombre: la del anterior ya no se usa y ocupa unos 270 MB.
        ctx.cacheDir.listFiles { f -> f.name.startsWith("modelo.") }?.forEach { it.delete() }
    }

    /** Devuelve lo que el modelo propone; sin comprobar todavía contra la orden. */
    suspend fun entiende(orden: String): Pair<List<Accion>, Long> = withContext(Dispatchers.Default) {
        cerrojo.withLock {
            val e = checkNotNull(engine) { "Modelo sin cargar" }
            val t = System.nanoTime()
            // topK = 1: siempre la misma respuesta para la misma orden
            val salida = e.createSession(SessionConfig(SamplerConfig(topK = 1, topP = 1.0, temperature = 1.0, seed = 1))).use {
                it.generateContent(listOf(InputData.Text(Lector.entrada(orden.take(400)))))
            }
            Lector.lee(salida) to (System.nanoTime() - t) / 1_000_000
        }
    }
}
