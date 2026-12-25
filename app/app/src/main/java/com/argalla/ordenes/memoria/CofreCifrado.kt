package com.argalla.ordenes.memoria

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Un fichero cifrado por perfil en `files/memoria/`. La clave AES-256 vive en el Android Keystore
 * y no sale de él: copiar el fichero a otro sitio no sirve para leerlo. Las copias de Android están desactivadas.
 */
class CofreCifrado(ctx: Context) : Cofre {
    private val dir = File(ctx.filesDir, "memoria").apply { mkdirs() }
    private fun fichero(perfil: String) = AtomicFile(File(dir, perfil.replace(Regex("[^a-z0-9_-]"), "_") + ".bin"))

    private val clave: SecretKey by lazy {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    override fun lee(perfil: String): List<Recuerdo> {
        val f = fichero(perfil)
        if (!f.baseFile.exists()) return emptyList()
        return try {
            val b = f.readFully()
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, clave, GCMParameterSpec(128, b, 0, 12)) }
            val a = JSONArray(String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8))
            // una clase que esta versión no conoce (la guardó una más nueva) se salta: perder ese recuerdo es mejor que perderlos todos
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val clase = runCatching { Clase.valueOf(o.getString("clase")) }.getOrNull() ?: return@mapNotNull null
                Recuerdo(o.getLong("id"), clase, o.getString("clave"), o.getString("valor"), o.getString("ver"), o.getLong("cuando"))
            }
        } catch (_: Exception) {
            // ilegible (clave perdida al restaurar el teléfono, fichero roto): se empieza de cero antes que fallar cada orden
            emptyList()
        }
    }

    override fun guarda(perfil: String, todo: List<Recuerdo>) {
        val a = JSONArray()
        todo.forEach { r -> a.put(JSONObject().put("id", r.id).put("clase", r.clase.name).put("clave", r.clave).put("valor", r.valor).put("ver", r.ver).put("cuando", r.cuando)) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, clave) }
        val cifrado = c.doFinal(a.toString().toByteArray(Charsets.UTF_8))
        val f = fichero(perfil)
        val out = f.startWrite()
        try { out.write(c.iv); out.write(cifrado); f.finishWrite(out) } catch (e: Exception) { f.failWrite(out); throw e }
    }

    override fun borra(perfil: String) { fichero(perfil).delete() }

    private companion object { const val ALIAS = "ordenes_memoria" }
}
