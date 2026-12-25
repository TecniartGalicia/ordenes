package com.argalla.ordenes.ejecutar

import android.content.Context
import com.argalla.ordenes.R
import com.argalla.ordenes.nucleo.Comprobador
import org.json.JSONArray
import org.json.JSONObject

/** Notas y listas del usuario. Solo en el teléfono. */
class Almacen(private val ctx: Context) {
    private val p = ctx.getSharedPreferences("almacen", Context.MODE_PRIVATE)
    private fun textos(a: JSONArray) = (0 until a.length()).map(a::getString)

    fun nota(t: String) = p.edit().putString("notas", JSONArray(listOf(t) + textos(JSONArray(p.getString("notas", "[]")))).toString()).apply()

    fun notas(q: String?): List<String> {
        val todas = textos(JSONArray(p.getString("notas", "[]")))
        val k = q?.let(Comprobador::llano).orEmpty()
        return if (k.isEmpty()) todas else todas.filter { k in Comprobador.llano(it) }
    }

    private fun listas() = JSONObject(p.getString("listas", "{}")!!)
    private fun guarda(o: JSONObject) = p.edit().putString("listas", o.toString()).apply()

    /** «la compra», «compras» y «compra» son la misma lista. */
    private fun nombre(o: JSONObject, dicho: String?): String {
        val d = dicho?.trim().orEmpty().ifEmpty { (ctx.applicationContext as com.argalla.ordenes.App).textos.getString(R.string.lista_compra) }
        fun raiz(s: String) = Comprobador.llano(s).removePrefix("la ").removePrefix("el ").removeSuffix("s")
        return o.keys().asSequence().firstOrNull { raiz(it) == raiz(d) } ?: d
    }

    fun crea(dicho: String) { val o = listas(); val n = nombre(o, dicho); if (!o.has(n)) guarda(o.put(n, JSONArray())) }

    fun mete(dicho: String?, cosa: String): String {
        val o = listas()
        val n = nombre(o, dicho)
        val l = textos(o.optJSONArray(n) ?: JSONArray()) + cosa.split(Regex(",| y | and ")).map(String::trim).filter(String::isNotEmpty)
        guarda(o.put(n, JSONArray(l.distinct())))
        return n
    }

    fun saca(dicho: String?, cosa: String): Boolean {
        val o = listas()
        val n = nombre(o, dicho)
        val l = textos(o.optJSONArray(n) ?: return false)
        val k = Comprobador.llano(cosa)
        val q = l.filterNot { Comprobador.llano(it) == k }
        if (q.size == l.size) return false
        guarda(o.put(n, JSONArray(q)))
        return true
    }

    fun lista(dicho: String?): Pair<String, List<String>> { val o = listas(); val n = nombre(o, dicho); return n to textos(o.optJSONArray(n) ?: JSONArray()) }
}
