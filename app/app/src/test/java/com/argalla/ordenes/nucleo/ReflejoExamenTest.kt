package com.argalla.ordenes.nucleo

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Lo que cuestan las reglas nuevas del Reflejo (quitar algo del reloj, disparadores obligatorios), medido con las predicciones de la
 * v6 sobre el examen de 5.555 órdenes: cuántas órdenes que el modelo pequeño se quedaba pasan ahora al agente, y de esas cuántas había
 * acertado. Sin el fichero (no está en git), se salta.
 */
class ReflejoExamenTest {
    private val r = Reflejo.lee(File("src/main/assets/reflejo.json").readText())
    private val examen = File("../../entreno/kaggle-salida/ordenes-entreno-v6/v6b/test_salida.jsonl")

    private fun acciones(a: JSONArray) = (0 until a.length()).map { i ->
        val c = a.getJSONArray(i)
        val d = c.getJSONObject(1)
        Accion(c.getString(0), d.keys().asSequence().associateWith { d.getString(it) })
    }

    @Test fun `las reglas nuevas cuestan poco en el examen`() {
        assumeTrue(examen.exists())
        var total = 0; var acertadasPerdidas = 0; var falladasSalvadas = 0
        val porAccion = HashMap<String, Int>()
        val ejemplos = ArrayList<String>()
        examen.forEachLine { l ->
            val o = JSONObject(l)
            total++
            val pred = acciones(o.getJSONArray("pred"))
            val d = r.decide(o.getString("texto"), pred)
            if (d is Reflejo.Decision.Cabeza && d.motivo in Reflejo.MOTIVOS_NUEVOS) {
                if (o.getBoolean("ok")) { acertadasPerdidas++; porAccion.merge(pred.first().nombre, 1, Int::plus); if (ejemplos.size < 40) ejemplos += "${pred.first().nombre}: ${o.getString("texto")}" }
                else falladasSalvadas++
            }
        }
        println("examen $total: acertadas que pasan al agente $acertadasPerdidas, falladas que pasan al agente $falladasSalvadas; por acción $porAccion")
        ejemplos.forEach { println("  $it") }
        assertTrue("se pierden $acertadasPerdidas acertadas", acertadasPerdidas <= total / 100)
    }
}
