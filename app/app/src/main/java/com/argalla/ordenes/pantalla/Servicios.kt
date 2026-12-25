package com.argalla.ordenes.pantalla

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.argalla.ordenes.App
import com.argalla.ordenes.nucleo.Comprobador
import com.argalla.ordenes.nucleo.Delante
import com.argalla.ordenes.nucleo.Foto
import com.argalla.ordenes.nucleo.Pantalla
import com.argalla.ordenes.nucleo.Trozo
import com.argalla.ordenes.nucleo.Guardia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Toca, escribe y lee en la pantalla, solo cuando el usuario lo pide. Lo que ve solo se apunta con el registro de pruebas encendido. */
class ServicioPantalla : AccessibilityService(), Pantalla {
    companion object {
        @Volatile var activo: ServicioPantalla? = null
            private set
    }

    private var flotante: Flotante? = null
    private val examen by lazy { Examen(application as App) { flotante } }
    private val mano = android.os.Handler(android.os.Looper.getMainLooper())
    private val depurable get() = (application as App).depurable

    private val apagada = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { flotante?.pantallaApagada() }
    }

    /**
     * Solo en las versiones depurables y con la llave de pruebas puesta (`adb shell setprop debug.ordenes.pruebas 1`):
     * adb shell am broadcast -a com.argalla.ordenes.PRUEBA
     *   --es burbuja llama|apaga|mira · --es modo SIEMPRE|ORDEN|LLAMADA · --es dicho "…" · --es wav voz.wav · --ez micro true · --ez censo true
     */
    private val pruebas = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (!com.argalla.ordenes.nucleo.Pruebas.porDifusion(depurable) { (application as App).llavePruebas() }) return
            i.getStringExtra("modo")?.let { getSharedPreferences("app", MODE_PRIVATE).edit().putString("burbuja", it).apply(); flotante?.mira() }
            i.getStringExtra("burbuja")?.let { when (it) { "llama" -> flotante?.llama(); "apaga" -> flotante?.pantallaApagada(); else -> flotante?.mira() } }
            i.getStringExtra("dicho")?.let { flotante?.dicho(it) }
            i.getStringExtra("examen")?.let { examen.empieza(it) }
            // --es voz propia|telefono: qué reconoce la voz (para compararlos con los mismos audios)
            i.getStringExtra("voz")?.let { (application as App).vozPropia = it == "propia" }
            i.getStringExtra("responde")?.let { examen.responde(it) }
            i.getStringExtra("wav")?.let { w -> flotante?.llama { com.argalla.ordenes.voz.FicheroWav(java.io.File(getExternalFilesDir(null), w)) } }
            // --es mtp si|no: enciende o apaga el acelerador de escritura del agente y suelta el modelo para que se note
            i.getStringExtra("mtp")?.let { v -> (application as App).run { motorAgente.acelerado = v == "si"; ambito.launch { motorAgente.reinicia() } } }
            if (i.getBooleanExtra("micro", false)) pruebaMicro()
            if (i.getBooleanExtra("censo", false)) censo()
            if (i.getBooleanExtra("lectura", false)) censoLectura()
            // --es adelanto si|no: leer las instrucciones del paso siguiente mientras la pantalla se asienta (apagado hasta medirlo)
            i.getStringExtra("adelanto")?.let { v -> (application as App).run { motorAgente.adelanto = v == "si"; ambito.launch { motorAgente.reinicia() } } }
        }
    }

    override fun onServiceConnected() {
        activo = this
        flotante = Flotante(this)
        androidx.core.content.ContextCompat.registerReceiver(this, apagada, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        // pide el permiso DUMP, que tiene adb; como ese permiso se le puede conceder a mano a una app, además hace falta la llave de pruebas
        if (depurable) androidx.core.content.ContextCompat.registerReceiver(this, pruebas, android.content.IntentFilter("com.argalla.ordenes.PRUEBA"), android.Manifest.permission.DUMP, null, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        flotante?.mira()
    }

    private fun recoge() {
        if (activo === this) activo = null
        flotante?.let { f ->
            f.cierra(); flotante = null
            runCatching { unregisterReceiver(apagada) }
            if (depurable) runCatching { unregisterReceiver(pruebas) }
        }
    }

    // Solo se borra si es esta misma: al reactivar el permiso la nueva conexión puede llegar antes de que se cierre la vieja
    override fun onUnbind(intent: Intent?): Boolean { recoge(); return super.onUnbind(intent) }
    override fun onDestroy() { recoge(); super.onDestroy() }

    // Del contenido de los avisos no se usa nada, pero hay que pedirlos: sin ellos Android entrega una copia vieja de la pantalla.
    // Lo único que se mira es que ha cambiado la ventana de delante, para poner o quitar la burbuja.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) flotante?.mira()
    }

    /** El dueño llama a la burbuja (panel rápido, asistente del teléfono): aparece y escucha. */
    fun llamaBurbuja(trasMs: Long = 0) { mano.postDelayed({ flotante?.llama() }, trasMs) }
    fun miraBurbuja() { flotante?.mira() }

    fun cierraPanel() { performGlobalAction(if (Build.VERSION.SDK_INT >= 31) GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE else GLOBAL_ACTION_BACK) }

    /** El paquete de la app que se ve ahora mismo (también si es la nuestra); null si no se ve ninguna. */
    fun arriba(): String? = runCatching { windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }?.root?.packageName?.toString() }.getOrNull()

    /** La app de delante sin contar la nuestra; si no hay ninguna, cuenta como la pantalla de inicio. */
    override fun delante(): Delante {
        val p = raiz()?.packageName?.toString().orEmpty()
        val inicio = p.isEmpty() || p == packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val nombre = if (p.isEmpty()) "" else nombreDe(p)
        val telefono = p.isNotEmpty() && p == (getSystemService(TELECOM_SERVICE) as TelecomManager).defaultDialerPackage
        return Delante(nombre, p, inicio, arriba() == packageName, p.isNotEmpty() && Guardia.esReservada(nombre, p), telefono)
    }

    // leer la pantalla son muchas llamadas a Android: fuera del hilo principal
    override suspend fun quieta(primera: Long, paso: Long): Foto = withContext(Dispatchers.Default) { super.quieta(primera, paso) }

    override suspend fun trasPaso(antes: Foto, espera: Long): Foto = withContext(Dispatchers.Default) { super.trasPaso(antes, espera) }

    override fun bloqueada(): Boolean =
        (getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked || !(getSystemService(POWER_SERVICE) as android.os.PowerManager).isInteractive

    /**
     * La pantalla tras pedir un desplazamiento. Para saber cuándo ha dejado de moverse no la relee entera (es caro):
     * mira dónde están tres cosas de las que se veían, que es casi gratis, hasta que se quedan quietas.
     */
    override suspend fun trasDesplazar(antes: Foto): Foto = withContext(Dispatchers.Default) {
        val sondas = antes.sondas().filterIsInstance<AccessibilityNodeInfo>()
        if (sondas.isEmpty()) return@withContext quieta(150, 150)
        fun donde() = sondas.map { n -> if (runCatching { n.refresh() }.getOrDefault(false) && n.isVisibleToUser) Rect().also(n::getBoundsInScreen).flattenToString() else "-" }
        var previa = donde()
        var movido = false
        var iguales = 0
        val t0 = android.os.SystemClock.elapsedRealtime()
        while (android.os.SystemClock.elapsedRealtime() - t0 < 3000) {
            delay(70)
            val ahora = donde()
            if (ahora != previa) { movido = true; iguales = 0 } else iguales++
            previa = ahora
            if (movido && iguales >= 2) break
            // medio segundo sin que nada se mueva: no había más que bajar
            if (!movido && android.os.SystemClock.elapsedRealtime() - t0 > 500) break
        }
        mira()
    }

    /**
     * Todo lo escrito dentro de [zona], también lo que queda fuera de la pantalla: una página web lo tiene entero, y muchas listas
     * guardan algo más de lo que enseñan. Una fila tocable va con el texto de todas sus casillas. No lee contraseñas.
     */
    override suspend fun todo(f: Foto): List<Trozo> = withContext(Dispatchers.Default) { (f.lista as? AccessibilityNodeInfo)?.let { todoEn(it) }.orEmpty() }

    private fun propio(n: AccessibilityNodeInfo) = (n.text?.takeIf { it.isNotBlank() } ?: n.contentDescription ?: "").toString().replace(Regex("\\s+"), " ").trim()

    /** El texto de una fila: el suyo y, si es tocable, el de sus casillas (hasta 8). El mismo para buscar y para comprobar antes de tocar. */
    private fun textoFila(n: AccessibilityNodeInfo, cuenta: IntArray = IntArray(1), max: Int = 5000): String {
        val l = ArrayList<String>()
        fun dentro(x: AccessibilityNodeInfo, prof: Int) {
            if (prof > 12 || l.size >= 8 || cuenta[0]++ > max) return
            for (i in 0 until x.childCount) {
                val h = x.getChild(i) ?: continue
                if (h.isPassword) continue
                // en una página web el enlace ya lleva escrito lo de dentro: no se repite
                propio(h).takeIf { t -> t.isNotEmpty() && l.none { it.contains(t) } }?.let { l += it }
                dentro(h, prof + 1)
            }
        }
        if (n.isPassword) return ""
        propio(n).takeIf { it.isNotEmpty() }?.let { l += it }
        if (n.isClickable) dentro(n, 0)
        return l.joinToString(", ").take(1500)
    }

    private fun todoEn(zona: AccessibilityNodeInfo, max: Int = 5000): List<Trozo> {
        val out = ArrayList<Trozo>()
        val vistos = IntArray(1)
        fun baja(n: AccessibilityNodeInfo, prof: Int) {
            if (vistos[0]++ > max || prof > 70 || n.isPassword) return
            if (n.isClickable || n.childCount == 0) {
                val t = textoFila(n, vistos, max)
                if (t.isNotEmpty()) out += Trozo(t, n.isVisibleToUser, n)
                if (n.isClickable && t.isNotEmpty()) return
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { baja(it, prof + 1) }
        }
        baja(zona, 0)
        return out
    }

    override fun textoDe(asa: Any): String? = (asa as? AccessibilityNodeInfo)?.takeIf { runCatching { it.refresh() }.getOrDefault(false) }?.let { textoFila(it) }

    override fun trae(asa: Any): Boolean = (asa as? AccessibilityNodeInfo)?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id) == true
    override fun seVe(asa: Any): Boolean? = (asa as? AccessibilityNodeInfo)?.takeIf { runCatching { it.refresh() }.getOrDefault(false) }?.isVisibleToUser
    override fun tocaAsa(asa: Any): Boolean = (asa as? AccessibilityNodeInfo)?.let(::toca) == true

    /** B0: ¿llega sonido de verdad al micrófono con otra app delante? Android entrega ceros a quien no deja grabar. */
    private fun pruebaMicro() = Thread {
        val m = com.argalla.ordenes.voz.Microfono()
        val ok = m.abre()
        var pico = 0; var suma = 0.0; var n = 0
        val b = ShortArray(1024)
        if (ok) {
            val hasta = android.os.SystemClock.elapsedRealtime() + 2000
            while (android.os.SystemClock.elapsedRealtime() < hasta) {
                val k = m.lee(b); if (k <= 0) break
                for (j in 0 until k) { val v = kotlin.math.abs(b[j].toInt()); if (v > pico) pico = v; suma += v.toDouble() * v; n++ }
            }
            m.cierra()
        }
        android.util.Log.d("Ordenes", "MICRO delante=${arriba()} abre=$ok muestras=$n pico=$pico rms=${"%.1f".format(kotlin.math.sqrt(suma / maxOf(1, n)))}")
    }.start()

    /** Solo en la versión de pruebas: cuánto texto juntaría para resumir lo de delante. Solo cuenta; no apunta nada de lo que pone. */
    private fun censoLectura() = (application as App).ambito.launch {
        val t = android.os.SystemClock.elapsedRealtime()
        val f = quieta()
        val l = com.argalla.ordenes.nucleo.LecturaLarga()
        l.pon(todo(f).map { it.texto })
        android.util.Log.d("Ordenes", "LECTURA cargando=${f.cargando} letras=${l.texto.length} partes=${l.partes().size} recortado=${l.recortado} ms=${android.os.SystemClock.elapsedRealtime() - t}")
    }

    /** B0: cuánto se deja leer la app de delante. Solo cuenta; no apunta nada de lo que pone. */
    private fun censo() {
        val f = mira()
        val e = f.vista.elementos
        android.util.Log.d("Ordenes", "CENSO paquete=${delante().paquete} elementos=${e.size} tocables=${e.count { it.n > 0 }} con_texto=${e.count { it.texto.isNotEmpty() }} letras=${e.sumOf { it.texto.length }} sigue=${f.vista.sigue} cargando=${f.cargando} sinPagina=${f.sinPagina} identidad=${Guardia.pideIdentidad(f.vista)}")
    }
    override fun onInterrupt() = Unit

    /** La ventana de la app que hay delante (nunca la nuestra ni el teclado, que también es una ventana). */
    private fun raiz(): AccessibilityNodeInfo? =
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.sortedByDescending { it.layer }.mapNotNull { it.root }.firstOrNull { it.packageName != packageName && it.packageName != "com.android.systemui" }

    fun nombreDe(p: String): String = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() } catch (_: Exception) { p }

    override fun mira(): Foto {
        if (Build.VERSION.SDK_INT >= 33) clearCache()
        val r = raiz()
        val p = r?.packageName?.toString().orEmpty()
        val nombre = nombreDe(p)
        return Lectura.lee(r, nombre, p.isNotEmpty() && p == (getSystemService(TELECOM_SERVICE) as TelecomManager).defaultDialerPackage, p.isNotEmpty() && Guardia.esReservada(nombre, p))
    }

    private fun nodo(f: Foto, n: Int) = f.asa(n) as? AccessibilityNodeInfo
    override fun toca(f: Foto, n: Int): Boolean = nodo(f, n)?.let(::toca) == true
    override fun mantiene(f: Foto, n: Int): Boolean = nodo(f, n)?.let { it.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) || gesto(it, 700) } == true
    override fun escribe(f: Foto, n: Int, texto: String): Boolean = nodo(f, n)?.let { escribeEn(it, texto) } == true
    override fun desplaza(f: Foto, abajo: Boolean): Boolean = desplazaNodo(f.lista as? AccessibilityNodeInfo, abajo)

    private fun escribeEn(n: AccessibilityNodeInfo, t: String): Boolean {
        if (n.isPassword) return false
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t) })) return true
        // Algunos campos solo se dejan escribir después de tocarlos
        return toca(n) && escribeEnFoco(t)
    }

    override fun intro(): Boolean {
        val n = todos(raiz()).firstOrNull { it.isEditable && it.isFocused } ?: return false
        return Build.VERSION.SDK_INT >= 30 && n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    private fun desplazaNodo(n: AccessibilityNodeInfo?, abajo: Boolean): Boolean =
        n?.performAction(if (abajo) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true || desliza(if (abajo) "down" else "up")

    private fun todos(n: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo> = ArrayList(), prof: Int = 0): List<AccessibilityNodeInfo> {
        if (n == null || prof > 60 || out.size > 3000) return out
        if (n.isVisibleToUser) out += n
        for (i in 0 until n.childCount) todos(n.getChild(i), out, prof + 1)
        return out
    }

    private fun texto(n: AccessibilityNodeInfo) = (n.text ?: n.contentDescription ?: n.hintText)?.toString().orEmpty()

    /** Lo que se pulsaría con «pulsa [objetivo]»: el texto exacto igual, o el más corto que lo contenga como palabras. */
    private fun elige(objetivo: String): AccessibilityNodeInfo? {
        val o = Comprobador.llano(objetivo)
        if (o.isEmpty()) return null
        val nodos = todos(raiz()).map { it to Comprobador.llano(texto(it)) }.filter { it.second.isNotEmpty() }
        return (nodos.firstOrNull { it.second == o } ?: nodos.filter { " ${it.second} ".contains(" $o ") }.minByOrNull { it.second.length })?.first
    }

    /** El rótulo de lo que tocaría «pulsa [objetivo]», para que Guardia juzgue lo que se toca de verdad y no lo que se dijo. */
    override fun queTocaria(objetivo: String): String? = elige(objetivo)?.let(::texto)

    /** Pulsa lo que [queTocaria] dice, y solo si sigue siendo eso: si la pantalla cambió entre la confirmación y el toque, no pulsa. */
    override fun pulsa(objetivo: String, rotulo: String?): Boolean {
        val n = elige(objetivo) ?: return false
        // el mismo rótulo que se juzgó (sin distinguir mayúsculas): «Pagar 23,10 €» no vale por «Pagar 23.10 €»
        if (rotulo != null && !texto(n).trim().equals(rotulo.trim(), ignoreCase = true)) return false
        return toca(n)
    }

    fun pulsaId(id: String): Boolean = todos(raiz()).firstOrNull { it.viewIdResourceName == id }?.let(::toca) ?: false

    private fun toca(n: AccessibilityNodeInfo): Boolean {
        var p: AccessibilityNodeInfo? = n
        while (p != null && !p.isClickable) p = p.parent
        if (p?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        return gesto(n, 60)
    }

    private fun gesto(n: AccessibilityNodeInfo, ms: Long): Boolean {
        val r = Rect().also(n::getBoundsInScreen)
        if (r.isEmpty) return false
        val camino = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(camino, 0, ms)).build(), null, null)
    }

    /** «Escribe …»: en el campo que tiene el foco, o en el primero que haya. Nunca en uno de contraseña. */
    fun escribeEnFoco(t: String): Boolean {
        val campos = todos(raiz()).filter { it.isEditable && !it.isPassword }
        val n = campos.firstOrNull { it.isFocused } ?: campos.firstOrNull() ?: return false
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t) })
    }

    fun desliza(dir: String): Boolean {
        val m = resources.displayMetrics
        val (w, h) = m.widthPixels.toFloat() to m.heightPixels.toFloat()
        val camino = Path().apply {
            when (dir) {
                "down" -> { moveTo(w / 2, h * .72f); lineTo(w / 2, h * .28f) }
                "up" -> { moveTo(w / 2, h * .28f); lineTo(w / 2, h * .72f) }
                "left" -> { moveTo(w * .2f, h / 2); lineTo(w * .8f, h / 2) }
                else -> { moveTo(w * .8f, h / 2); lineTo(w * .2f, h / 2) }
            }
        }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(camino, 0, 300)).build(), null, null)
    }

    override fun ve(donde: String): Boolean = performGlobalAction(
        when (donde) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            else -> GLOBAL_ACTION_NOTIFICATIONS
        },
    )

    fun bloquea() = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    fun captura() = Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)

    fun lee(): String = todos(raiz()).filter { !it.isPassword && it.childCount == 0 }.map(::texto).filter { it.isNotBlank() }.distinct().joinToString(". ").take(1500)
}

data class Aviso(val app: String, val quien: String, val texto: String, val sbn: StatusBarNotification)

/** Lee los avisos que están ahora mismo en la barra, para «léeme los mensajes» y «contéstale que sí». No los guarda. */
class ServicioAvisos : NotificationListenerService() {
    companion object {
        @Volatile var activo: ServicioAvisos? = null
            private set
    }

    override fun onListenerConnected() { activo = this }
    override fun onListenerDisconnected() { activo = null }

    private fun nombreApp(p: String) = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() } catch (_: Exception) { p }

    fun avisos(): List<Aviso> = activeNotifications.orEmpty()
        .filter { it.packageName != packageName && it.isClearable && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        .sortedByDescending { it.postTime }
        .mapNotNull { s ->
            val e = s.notification.extras
            val t = e.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return@mapNotNull null
            Aviso(nombreApp(s.packageName), e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(), t, s)
        }

    private fun accionResponder(a: Aviso) = a.sbn.notification.actions?.firstOrNull { x -> x.remoteInputs?.any { it.allowFreeFormInput } == true }

    fun ultimoConRespuesta(): Aviso? = avisos().firstOrNull { accionResponder(it) != null }

    /** El aviso que se enseñó al confirmar, si sigue ahí: si entre el «sí» y el envío llega otro mensaje, no se contesta a otra persona. */
    fun conRespuesta(clave: String): Aviso? = avisos().firstOrNull { it.sbn.key == clave && accionResponder(it) != null }

    fun responde(a: Aviso, texto: String): Boolean {
        val accion = accionResponder(a) ?: return false
        val entradas = accion.remoteInputs
        val i = Intent()
        RemoteInput.addResultsToIntent(entradas, i, Bundle().apply { entradas.forEach { putCharSequence(it.resultKey, texto) } })
        return try { accion.actionIntent.send(this, 0, i); true } catch (_: Exception) { false }
    }

    fun sonando(): String? {
        val m = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val d = m.getActiveSessions(ComponentName(this, ServicioAvisos::class.java)).firstNotNullOfOrNull { it.metadata } ?: return null
        return listOfNotNull(d.getString(MediaMetadata.METADATA_KEY_TITLE), d.getString(MediaMetadata.METADATA_KEY_ARTIST)).joinToString(", ").ifEmpty { null }
    }
}
