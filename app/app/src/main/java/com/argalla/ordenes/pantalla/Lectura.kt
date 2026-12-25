package com.argalla.ordenes.pantalla

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.argalla.ordenes.nucleo.Elemento
import com.argalla.ordenes.nucleo.Foto
import com.argalla.ordenes.nucleo.Vista

/** Convierte el árbol de accesibilidad en la lista corta que entiende el modelo; el asa de cada número es su nodo. */
object Lectura {
    private const val MAX = 90
    private const val LARGO = 140

    fun lee(raiz: AccessibilityNodeInfo?, app: String, esTelefono: Boolean, reservada: Boolean): Foto {
        val elementos = ArrayList<Elemento>()
        val nodos = HashMap<Int, AccessibilityNodeInfo>()
        var lista: AccessibilityNodeInfo? = null
        var area = 0
        var cortada = false
        var web: AccessibilityNodeInfo? = null
        val ruedas = ArrayList<Boolean>()

        fun propio(n: AccessibilityNodeInfo) = corta((n.text?.takeIf { it.isNotBlank() } ?: n.contentDescription ?: "").toString())
        fun tocable(n: AccessibilityNodeInfo) = n.isClickable || n.isLongClickable || n.isEditable || n.isCheckable

        /** Textos de dentro que no tienen botón propio: son el rótulo de la fila. */
        fun rotulo(n: AccessibilityNodeInfo, out: MutableList<String>, prof: Int = 0) {
            if (prof > 12 || out.size > 6) return
            for (i in 0 until n.childCount) {
                val h = n.getChild(i) ?: continue
                if (!h.isVisibleToUser || (tocable(h) && !h.isCheckable)) continue
                // en una página web el enlace ya lleva escrito lo de dentro: no se repite
                propio(h).takeIf { t -> t.isNotEmpty() && out.none { it.contains(t) } }?.let { out += it }
                rotulo(h, out, prof + 1)
            }
        }

        /** La casilla de una fila suele ser un hijo: su estado es el de la fila. */
        fun casilla(n: AccessibilityNodeInfo, prof: Int = 0): AccessibilityNodeInfo? {
            if (n.isCheckable) return n
            if (prof > 8) return null
            for (i in 0 until n.childCount) n.getChild(i)?.takeIf { it.isVisibleToUser && !it.isClickable }?.let { h -> casilla(h, prof + 1)?.let { return it } }
            return null
        }

        fun contiene(n: AccessibilityNodeInfo, prof: Int = 0): Boolean = prof < 12 && (0 until n.childCount).any { i -> n.getChild(i)?.let { it.isVisibleToUser && (tocable(it) || contiene(it, prof + 1)) } == true }

        fun recorre(n: AccessibilityNodeInfo, dentro: Boolean, prof: Int) {
            if (prof > 70 || !n.isVisibleToUser) return
            if (elementos.size >= MAX) { cortada = true; return }
            val nombreClase = n.className?.toString().orEmpty()
            if (web == null && nombreClase.endsWith("WebView")) web = n
            // sin rango (o con uno indeterminado, 3, desde Android 16) es una rueda de «cargando»; con él, una barra de progreso (la de una canción)
            if (nombreClase.endsWith("ProgressBar") && n.rangeInfo.let { it == null || it.type == 3 }) ruedas += web != null && generateSequence(n.parent) { it.parent }.take(70).any { it == web }
            // «bajar» es de arriba abajo: un carrusel o unas pestañas que se deslizan de lado no son la lista
            if (n.isScrollable && !deLado(n)) {
                val r = Rect().also(n::getBoundsInScreen)
                if (r.width() * r.height() > area) { area = r.width() * r.height(); lista = n }
            }
            var mio = dentro
            // La casilla de una fila ya se cuenta con la fila
            if (tocable(n) && !(dentro && n.isCheckable && !n.isClickable)) {
                val clase = n.className?.toString().orEmpty().substringAfterLast('.')
                val c = if (n.isEditable) null else casilla(n)
                val tipo = when {
                    n.isEditable -> "field"
                    c != null && ("Switch" in c.className.toString() || "Toggle" in c.className.toString()) -> "switch"
                    c != null -> "checkbox"
                    "Image" in clase && n.childCount == 0 -> "icon"
                    else -> "button"
                }
                var t = if (n.isPassword) "" else propio(n)
                if (n.isEditable && (t.isEmpty() || n.isShowingHintText)) t = ""
                if (!n.isEditable) {
                    val l = ArrayList<String>().also { if (t.isNotEmpty()) it += t }
                    rotulo(n, l)
                    t = corta(l.joinToString(", "))
                }
                val estado = buildList {
                    if (c != null) add(if (c.isChecked) "now active" else "now inactive")
                    if (n.isSelected) add("selected")
                    if (n.isFocused && n.isEditable) add("focused")
                    if (!n.isEnabled) add("disabled")
                }.joinToString(", ")
                // Los contenedores tocables sin nombre, con botones dentro, solo confunden
                if (t.isEmpty() && !n.isEditable && c == null && contiene(n)) { for (i in 0 until n.childCount) n.getChild(i)?.let { recorre(it, dentro, prof + 1) }; return }
                val num = nodos.size + 1
                nodos[num] = n
                elementos += Elemento(num, tipo, t, n.viewIdResourceName?.substringAfterLast('/').orEmpty(), estado, n.isPassword, n.isFocused && n.isEditable, if (n.isEditable) corta((n.hintText ?: n.contentDescription ?: "").toString()) else "", c?.isChecked, !n.isEnabled)
                mio = true
            } else if (!dentro) propio(n).takeIf { it.isNotEmpty() && elementos.lastOrNull()?.texto != it }?.let { elementos += Elemento(0, "text", it) }
            for (i in 0 until n.childCount) n.getChild(i)?.let { recorre(it, mio, prof + 1) }
        }
        raiz?.let { recorre(it, false, 0) }
        // el navegador enseña su barra antes que la página: sin página, o con ella vacía, aún está cargando (23-12, Samsung Internet)
        // un WebView pequeño y sin texto es un anuncio, no la página
        val vacia = web?.let { !tieneTexto(it) && ocupa(it) * 3 >= (raiz?.let(::ocupa) ?: 0) } == true
        val esNavegador = navegador.containsMatchIn(raiz?.packageName ?: "")
        val sinPagina = vacia || (web == null && esNavegador)
        // una página que cabe entera no se desplaza, pero su texto se lee igual
        if (lista == null) lista = web
        val mas = cortada || lista?.actionList?.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD } == true
        val arriba = lista?.actionList?.none { it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD } != false
        return Foto(Vista(app, elementos, mas, esTelefono, arriba), reservada, nodos, lista, Foto.carga(esNavegador, web != null, vacia, ruedas), sinPagina)
    }

    private fun ocupa(n: AccessibilityNodeInfo) = Rect().also(n::getBoundsInScreen).let { it.width() * it.height() }

    private val navegador = Regex("^(com\\.android\\.chrome|com\\.chrome\\.|com\\.sec\\.android\\.app\\.sbrowser|org\\.mozilla\\.|com\\.microsoft\\.emmx|com\\.brave\\.browser|com\\.opera\\.|com\\.duckduckgo\\.|com\\.vivaldi\\.)")

    private fun tieneTexto(n: AccessibilityNodeInfo, prof: Int = 0): Boolean = prof < 40 && (0 until n.childCount).any { i ->
        n.getChild(i)?.let { h -> !h.text.isNullOrBlank() || !h.contentDescription.isNullOrBlank() || tieneTexto(h, prof + 1) } == true
    }

    private fun deLado(n: AccessibilityNodeInfo): Boolean {
        val clase = n.className?.toString().orEmpty()
        if ("ViewPager" in clase || "HorizontalScrollView" in clase) return true
        val a = n.actionList.map { it.id }
        val lado = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id in a || AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id in a
        val vertical = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id in a || AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id in a
        return lado && !vertical
    }

    private fun corta(s: String) = s.replace(Regex("\\s+"), " ").replace('"', '\'').trim().let { com.argalla.ordenes.nucleo.Guardia.recorta(it, LARGO) }
}
