package com.argalla.ordenes.ejecutar

import com.argalla.ordenes.R
import com.argalla.ordenes.nucleo.Delante
import com.argalla.ordenes.nucleo.Elemento
import com.argalla.ordenes.nucleo.Foto
import com.argalla.ordenes.nucleo.Pantalla
import com.argalla.ordenes.nucleo.Trozo
import com.argalla.ordenes.nucleo.Vista
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Una lista larga de prueba: enseña [porPantalla] filas desde [arriba] y baja de [porPantalla] en [porPantalla].
 * [cargadas]: cuántas filas tiene escritas la app aunque no se vean (una página web las tiene todas).
 */
class ListaDeGuion(filas: List<String>, val porPantalla: Int = 8, var arriba: Int = 0, val cargadas: Int = 0, val reservada: Boolean = false) : Pantalla {
    val filas = filas.toMutableList()
    val tocadas = ArrayList<String>()
    var bajadas = 0
    private fun vista() = Vista("Banco", filas.drop(arriba).take(porPantalla).mapIndexed { i, t -> Elemento(i + 1, "button", t) }, sigue = arriba + porPantalla < filas.size, alPrincipio = arriba == 0)
    override fun delante() = Delante("Banco", "es.prueba.banco", false, false, reservada)
    override fun mira() = vista().let { v -> Foto(v, reservada, v.elementos.associate { it.n to (arriba + it.n - 1) }, lista = "lista") }
    override suspend fun todo(f: Foto): List<Trozo> {
        // como una lista de Android: sin nada cargado, solo tiene escrito lo que se ve
        val desde = if (cargadas > 0) 0 else arriba
        val hasta = maxOf(arriba + porPantalla, cargadas).coerceAtMost(filas.size)
        return (desde until hasta).map { i -> Trozo(filas[i], i in arriba until arriba + porPantalla, i) }
    }
    override fun toca(f: Foto, n: Int) = true
    override fun mantiene(f: Foto, n: Int) = true
    override fun escribe(f: Foto, n: Int, texto: String) = true
    override fun desplaza(f: Foto, abajo: Boolean): Boolean { if (arriba + porPantalla >= filas.size) return false; arriba += porPantalla; bajadas++; return true }
    override fun tocaAsa(asa: Any) = true.also { tocadas += filas[asa as Int] }
    override fun trae(asa: Any) = true.also { arriba = (asa as Int) }
    override fun seVe(asa: Any): Boolean? = (asa as Int) in arriba until arriba + porPantalla
    override fun textoDe(asa: Any): String? = filas.getOrNull(asa as Int)
    override fun intro() = true
    override fun ve(donde: String) = true
    override fun queTocaria(objetivo: String): String? = null
    override fun pulsa(objetivo: String, rotulo: String?) = false
    override fun bloqueada() = false
}

class BuscadorTest {
    private var ahora = 0L
    private val apuntes = ArrayList<String>()
    private fun buscador(p: Pantalla?) = Buscador({ p }, { id, a -> "#$id" + a.joinToString("|", "(", ")") }, { t, r -> apuntes += if (r) "(reservado)" else t }, { Locale("es") }, { ahora })

    private val movimientos = List(200) { i -> if (i == 143) "Mercadona -50,00 €" else if (i % 25 == 3) "Netflix -${i},99 €" else "Gasto $i -${i + 1},00 €" }

    @Test fun `baja hasta encontrarlo`() = runTest {
        val p = ListaDeGuion(movimientos)
        val r = buscador(p).busca("busca un movimiento de 50 euros de Mercadona", false) {}
        assertTrue(r.toString(), r is Resultado.Hecho && "Mercadona -50,00 €" in r.texto)
        assertEquals(143 / 8, p.bajadas)
    }

    @Test fun `en una lista que carga al bajar, no dice que no esta hasta llegar al final`() = runTest {
        // la app tiene escritas 100 filas; la que se busca es la 143: hay que bajar para que cargue
        val p = ListaDeGuion(movimientos, cargadas = 100)
        val r = buscador(p).busca("busca un movimiento de 50 euros de Mercadona", false) {}
        assertTrue(r.toString(), r is Resultado.Hecho && "Mercadona -50,00 €" in r.texto)
    }

    @Test fun `en una lista que suelta las filas, hay mas encuentra la siguiente igual`() = runTest {
        val filas = List(40) { i -> if (i == 5 || i == 20) "Netflix -12,99 €" else "Gasto $i" }
        val b = buscador(ListaDeGuion(filas))
        val r1 = b.busca("busca Netflix", false) {}
        assertTrue(r1.toString(), r1 is Resultado.Hecho && r1.texto.startsWith("#${R.string.b_uno}("))
        val r2 = b.busca("hay más", true) {}
        assertTrue(r2.toString(), r2 is Resultado.Hecho && r2.texto.startsWith("#${R.string.b_uno}("))
        val r3 = b.busca("hay más", true) {}
        assertTrue(r3.toString(), r3 is Resultado.Hecho && r3.texto.startsWith("#${R.string.b_no_mas}("))
    }

    @Test fun `lo que queda por decir no se cuenta dos veces`() = runTest {
        // cinco iguales a la vista y dos más abajo
        val filas = List(5) { "Netflix -12,99 €" } + List(20) { "Gasto $it" } + List(2) { "Netflix -12,99 €" }
        val b = buscador(ListaDeGuion(filas, porPantalla = 8))
        b.busca("busca Netflix", false) {}
        b.busca("hay más", true) {}
        val r = b.busca("hay más", true) {}
        assertTrue(r.toString(), r is Resultado.Hecho && r.texto.startsWith("#${R.string.b_varios}(2|"))
    }

    @Test fun `dos filas iguales son dos cosas`() = runTest {
        val filas = List(30) { i -> if (i == 5 || i == 20) "Netflix -12,99 €" else "Gasto $i" }
        val b = buscador(ListaDeGuion(filas, cargadas = 30))
        val r = b.busca("busca Netflix", false) {}
        assertTrue(r.toString(), r is Resultado.Hecho && r.texto.startsWith("#${R.string.b_varios}(2|"))
    }

    @Test fun `abrelo no toca una fila que la lista ha reutilizado para otra cosa`() = runTest {
        val p = ListaDeGuion(movimientos, cargadas = 200)
        val b = buscador(p)
        b.busca("busca un movimiento de 50 euros de Mercadona", false) {}
        p.filas[143] = "Transferencia a Juan -50,00 €"
        assertTrue(b.abre(0) is Resultado.Error)
        assertTrue(p.tocadas.isEmpty())
    }

    @Test fun `si la app lo tiene todo cargado, lo encuentra sin bajar`() = runTest {
        val p = ListaDeGuion(movimientos, cargadas = 200)
        val r = buscador(p).busca("busca un movimiento de 50 euros de Mercadona", false) {}
        assertTrue(r is Resultado.Hecho && "Mercadona" in r.texto)
        assertEquals(0, p.bajadas)
    }

    @Test fun `dice que no esta solo despues de llegar al final`() = runTest {
        val p = ListaDeGuion(movimientos)
        val r = buscador(p).busca("busca un cargo de 999 euros", false) {}
        assertEquals(Resultado.Hecho("#${R.string.b_nada}(999) #${R.string.b_hasta}(Gasto 199 -200,00 €)", vacio = true), r)
        assertEquals(24, p.bajadas)
    }

    @Test fun `si no empezo arriba lo dice`() = runTest {
        val p = ListaDeGuion(movimientos, arriba = 160)
        val r = buscador(p).busca("busca un movimiento de 50 euros de Mercadona", false) {}
        assertEquals(Resultado.Hecho("#${R.string.b_nada_abajo}(mercadona 50)", vacio = true), r)
    }

    @Test fun `de tres en tres, hay mas y abre el segundo`() = runTest {
        // ningún Netflix a la vista: los ocho están escritos fuera de la pantalla
        val p = ListaDeGuion(movimientos, arriba = 8, cargadas = 200)
        val b = buscador(p)
        val r1 = b.busca("busca algo de Netflix", false) {}
        assertTrue(r1.toString(), r1 is Resultado.Hecho && r1.texto.startsWith("#${R.string.b_varios}(8|"))
        val r2 = b.busca("hay más", true) {}
        assertTrue(r2.toString(), r2 is Resultado.Hecho && r2.texto.startsWith("#${R.string.b_mas}(5|"))
        assertTrue(b.hayHallazgosEn("Banco"))
        val segundo = b.textoDe(1)!!
        assertEquals(Resultado.Hecho("#${R.string.hecho}()"), b.abre(1, segundo))
        assertEquals(listOf(segundo), p.tocadas)
        // lo aceptado ya no es lo que hay: no se toca
        assertTrue(b.abre(1, "otra cosa") is Resultado.Error)
    }

    @Test fun `en otra app, o pasado un rato, siguiente ya no es seguir buscando`() = runTest {
        val b = buscador(ListaDeGuion(movimientos, cargadas = 200))
        b.busca("busca algo de Netflix", false) {}
        assertTrue(b.hayBusquedaEn("Banco"))
        assertTrue(!b.hayBusquedaEn("Spotify"))
        ahora += 200_000
        assertTrue(!b.hayBusquedaEn("Banco"))
    }

    @Test fun `en una app reservada lo encontrado sale marcado y no se apunta`() = runTest {
        val p = ListaDeGuion(movimientos, cargadas = 200, reservada = true)
        val r = buscador(p).busca("busca un movimiento de 50 euros de Mercadona", false) {}
        assertTrue(r is Resultado.Hecho && r.reservado)
        assertTrue(apuntes.none { "Mercadona" in it || "mercadona" in it })
    }
}
