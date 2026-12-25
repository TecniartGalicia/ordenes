package com.argalla.ordenes.pantalla

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.snapshotFlow
import com.argalla.ordenes.App
import com.argalla.ordenes.Cara
import com.argalla.ordenes.Estado
import com.argalla.ordenes.MainActivity
import com.argalla.ordenes.Pendiente
import com.argalla.ordenes.R
import com.argalla.ordenes.voz.FuenteAudio
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** Cuándo se enseña la burbuja. */
enum class ModoBurbuja { SIEMPRE, ORDEN, LLAMADA }

/**
 * La burbuja que acompaña dentro de otras apps: un círculo con las ondas, que se toca para hablar, y una tarjeta arriba
 * con lo que ha entendido, la respuesta y, si hace falta, la confirmación.
 *
 * Se dibuja con el permiso de accesibilidad que ya tiene el servicio, sin «mostrar sobre otras apps».
 * No lee la pantalla mientras está quieta: solo al recibir una orden.
 */
class Flotante(private val servicio: ServicioPantalla) {
    private val app = servicio.application as App
    private val wm = servicio.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mano = Handler(Looper.getMainLooper())
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val d get() = servicio.resources.displayMetrics.density
    private fun dp(n: Int) = (n * d).toInt()
    private fun s(id: Int, vararg a: Any) = app.textos.getString(id, *a)

    private var boton: Ondas? = null
    private var pBoton: WindowManager.LayoutParams? = null
    private var tarjeta: LinearLayout? = null
    private var trabajo: Job? = null
    private var aviso: String? = null
    private var quiereEscuchar: (() -> FuenteAudio)? = null
    private var quiere = false
    private var quietaDesde = 0L

    /** Una orden ha sacado al dueño de la app, o la ha llamado él: se enseña hasta que la esconda o bloquee el teléfono. */
    private var activa = false
    /** El dueño la ha quitado de en medio: no vuelve hasta que la llame o bloquee el teléfono. */
    private var escondida = false

    val modo: ModoBurbuja get() = runCatching { ModoBurbuja.valueOf(prefs.getString("burbuja", null) ?: "ORDEN") }.getOrDefault(ModoBurbuja.ORDEN)
    val visible get() = boton != null

    // ---------- cuándo se ve ----------

    /** Ha cambiado la ventana de delante: se decide con calma, porque al abrir una app llegan varios avisos seguidos. */
    fun mira() { mano.removeCallbacks(revisa); mano.postDelayed(revisa, 220) }

    private val revisa = Runnable {
        val arriba = servicio.arriba()
        val nuestra = arriba == servicio.packageName
        val bloqueado = (servicio.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        // una orden que abre otra app (o manda al navegador, al mapa…) se lleva la burbuja con ella
        if (!nuestra && arriba != null && modo == ModoBurbuja.ORDEN && app.haySesion && SystemClock.elapsedRealtime() - app.sesion.ultimaAccion < 6_000) activa = true
        val ver = !escondida && (activa || modo == ModoBurbuja.SIEMPRE) && !nuestra && !bloqueado && arriba != null
        if (ver) pon() else if (nuestra || bloqueado) quita()
    }

    /** La llama el dueño (panel rápido, asistente del teléfono): aparece y escucha. */
    fun llama(prueba: (() -> FuenteAudio)? = null) {
        // con el teléfono bloqueado no se escucha a nadie, lo pida quien lo pida
        if ((servicio.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) return
        activa = true; escondida = false
        pon()
        toca(prueba)
    }

    /** Se apaga la pantalla: se acaba la conversación y, salvo que esté puesta para verse siempre, la burbuja no vuelve sola. */
    fun pantallaApagada() {
        activa = false; escondida = false
        cierraConversacion(olvida = true, todo = true)
        quita()
    }

    private fun esconde() {
        escondida = true; activa = false
        cierraConversacion(olvida = true)
        quita()
        ensenaAviso(s(R.string.bur_oculta), 4_000)
    }

    /** [todo]: también lo que se pidió desde la app (al apagar la pantalla). Al esconder la burbuja, solo lo de la burbuja. */
    private fun cierraConversacion(olvida: Boolean, todo: Boolean = false) {
        quiere = false; quiereEscuchar = null
        if (!app.haySesion) return
        val se = app.sesion
        // también si está a medias: sin esto seguiría desplazando la app o preguntaría en voz alta con la pantalla apagada
        if (se.enBurbuja || se.pendiente != null || (todo && se.ocupado)) se.abandona()
        if (olvida) se.olvidaPantalla()
    }

    // ---------- el círculo ----------

    private fun pon() {
        if (boton != null) return
        val lado = dp(64)
        val m = servicio.resources.displayMetrics
        val p = WindowManager.LayoutParams(
            lado, lado, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (prefs.getBoolean("burbuja_izq", false)) 0 else m.widthPixels - lado
            y = (m.heightPixels * prefs.getFloat("burbuja_y", .38f)).toInt()
        }
        val v = Ondas(servicio, { if (app.haySesion && app.sesion.enBurbuja) app.sesion.bandas() else null }, { if (app.haySesion && (app.sesion.enBurbuja || quiere)) app.sesion.fase else Fase.QUIETA })
        v.contentDescription = s(R.string.bur_toca)
        v.setOnClickListener { toca(null) }
        toques(v, p)
        try { wm.addView(v, p) } catch (_: WindowManager.BadTokenException) { return }
        boton = v; pBoton = p
        observa()
    }

    private fun quita() {
        trabajo?.cancel(); trabajo = null
        boton?.let { try { wm.removeViewImmediate(it) } catch (_: IllegalArgumentException) { } }
        boton = null; pBoton = null
        quitaTarjeta()
        if (app.haySesion && app.sesion.enBurbuja && !app.sesion.ocupado) app.sesion.cierraVoz()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun toques(v: View, p: WindowManager.LayoutParams) {
        val margen = ViewConfiguration.get(servicio).scaledTouchSlop
        var x0 = 0f; var y0 = 0f; var px = 0; var py = 0; var movida = false; var larga = false
        val mantener = Runnable { larga = true; v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); esconde() }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.rawX; y0 = e.rawY; px = p.x; py = p.y; movida = false; larga = false; mano.postDelayed(mantener, 700) }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - x0; val dy = e.rawY - y0
                    if (!movida && hypot(dx, dy) > margen) { movida = true; mano.removeCallbacks(mantener) }
                    if (movida && boton === v) { p.x = px + dx.toInt(); p.y = py + dy.toInt(); wm.updateViewLayout(v, p) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mano.removeCallbacks(mantener)
                    if (!larga && boton === v) { if (movida) suelta(v, p) else if (e.actionMasked == MotionEvent.ACTION_UP) toca(null) }
                }
            }
            true
        }
    }

    /** Al soltarla se pega al borde más cercano; soltada abajo del todo, se esconde. */
    private fun suelta(v: View, p: WindowManager.LayoutParams) {
        val m = servicio.resources.displayMetrics
        if (p.y > m.heightPixels * .86f) return esconde()
        val izq = p.x + v.width / 2 < m.widthPixels / 2
        p.y = p.y.coerceIn(dp(40), m.heightPixels - dp(140))
        prefs.edit().putBoolean("burbuja_izq", izq).putFloat("burbuja_y", p.y.toFloat() / m.heightPixels).apply()
        ValueAnimator.ofInt(p.x, if (izq) 0 else m.widthPixels - v.width).apply {
            duration = 180
            addUpdateListener { if (boton === v) { p.x = it.animatedValue as Int; try { wm.updateViewLayout(v, p) } catch (_: IllegalArgumentException) { } } }
        }.start()
    }

    // ---------- hablarle ----------

    private fun toca(prueba: (() -> FuenteAudio)?) {
        if (prueba == null && servicio.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return abreApp()
        val se = app.sesion
        observa()
        when {
            se.estado == Estado.CARGANDO -> { quiere = true; quiereEscuchar = prueba; aviso = s(R.string.cargando); pinta() }
            se.estado != Estado.LISTO -> abreApp()
            // tocarla mientras busca es «para»; al agente se le para con su botón
            se.ocupado -> if (se.enBurbuja && !se.agenteEnMarcha) se.abandona()
            se.voz && se.enBurbuja && se.fase == Fase.ESCUCHANDO -> se.cierraVoz()
            else -> { aviso = null; se.abreVoz(prueba, burbuja = true) }
        }
    }

    private fun abreApp() {
        runCatching { servicio.startActivity(Intent(servicio, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }


    /** Mira la sesión mientras la burbuja está puesta. No la crea: hasta que no se toca la burbuja no se carga el modelo. */
    private fun observa() {
        if (trabajo != null || !app.haySesion) return
        val se = app.sesion
        trabajo = app.ambito.launch {
            launch { snapshotFlow { se.cara }.collect { alCambiar(it) } }
            launch { se.oidoParcial.collect { if (se.enBurbuja && se.fase == Fase.ESCUCHANDO) pinta() } }
        }
    }

    private fun alCambiar(c: Cara) {
        if (quiere && c.estado == Estado.LISTO) { quiere = false; aviso = null; val p = quiereEscuchar; quiereEscuchar = null; if (boton != null) app.sesion.abreVoz(p, burbuja = true) }
        if (quiere && (c.estado == Estado.SIN_MODELO || c.estado == Estado.ERROR)) { quiere = false; aviso = null; abreApp() }
        // mientras el agente toca la pantalla, la burbuja no puede recibir sus toques
        boton?.let { v -> pBoton?.let { p ->
            val antes = p.flags
            p.flags = if (c.agente) p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            if (p.flags != antes) try { wm.updateViewLayout(v, p) } catch (_: IllegalArgumentException) { }
            v.invalidate()
        } }
        mano.removeCallbacks(recoge)
        if (c.enBurbuja && c.fase == Fase.QUIETA && c.pendiente == null && !c.ocupado) { quietaDesde = SystemClock.elapsedRealtime(); mano.postDelayed(recoge, 9_000) }
        pinta()
    }

    /** Tras contestar, la tarjeta se recoge sola y la conversación queda cerrada (lo encontrado se recuerda para «ábrelo»). */
    private val recoge = Runnable {
        if (!app.haySesion) return@Runnable
        val se = app.sesion
        if (se.enBurbuja && se.fase == Fase.QUIETA && se.pendiente == null && !se.ocupado) se.cierraVoz()
        quitaTarjeta()
    }

    // ---------- la tarjeta ----------

    private val oscuro get() = app.textos.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val tinta get() = if (oscuro) 0xFFE3E9E5.toInt() else 0xFF17201D.toInt()
    private val realce get() = if (oscuro) 0xFF7FD6C0.toInt() else 0xFF0B5D4E.toInt()
    private fun fondo(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    private fun tecla(t: String, lleno: Boolean, alPulsar: () -> Unit) = Button(app.textos).apply {
        text = t; isAllCaps = false; textSize = 16f; stateListAnimator = null; minHeight = dp(48)
        background = if (lleno) fondo(realce, 24) else null
        setTextColor(if (!lleno) realce else if (oscuro) 0xFF00382D.toInt() else 0xFFFFFFFF.toInt())
        setPadding(dp(20), 0, dp(20), 0)
        setOnClickListener { alPulsar() }
    }

    private fun ensenaAviso(t: String, ms: Long) {
        aviso = t; pinta(forzar = true)
        mano.postDelayed({ if (aviso == t) { aviso = null; pinta() } }, ms)
    }

    private fun quitaTarjeta() { tarjeta?.let { try { wm.removeViewImmediate(it) } catch (_: IllegalArgumentException) { } }; tarjeta = null }

    private fun pinta(forzar: Boolean = false) {
        val se = if (app.haySesion) app.sesion else null
        val a = aviso
        val hablando = se != null && se.voz && se.enBurbuja
        // la tarjeta del agente (qué hace, «Parar», confirmaciones) ocupa el mismo sitio: mientras trabaja, manda ella
        if ((!hablando && a == null) || (se?.agenteEnMarcha == true) || (boton == null && !forzar)) return quitaTarjeta()
        val principal: String
        val detalle: String
        val p = if (hablando) se!!.pendiente else null
        // lo que se pregunta no se va de la tarjeta mientras se espera la respuesta: nadie confirma sin leer qué confirma
        val pregunta = p?.pregunta
        if (a != null && !hablando) { principal = a; detalle = "" }
        else if (se!!.fase == Fase.ESCUCHANDO) {
            val oido = se.oidoParcial.value.parcial.replaceFirstChar(Char::uppercaseChar)
            if (pregunta != null) { principal = pregunta; detalle = oido.ifEmpty { se.vozDetalle } } 
            // tras contestar se sigue escuchando: la respuesta no se quita hasta que se diga algo
            else if (se.siguiendo && oido.isEmpty()) { principal = se.vozTexto; detalle = se.vozDetalle }
            else { principal = oido.ifEmpty { se.vozDetalle }; detalle = "" }
        }
        else if (pregunta != null && pregunta !in se.vozTexto) { principal = pregunta; detalle = se.vozDetalle }
        else { principal = se.vozTexto; detalle = se.vozDetalle }
        if (principal.isEmpty() && detalle.isEmpty() && p == null) return quitaTarjeta()

        val marco = tarjeta ?: LinearLayout(app.textos).apply {
            clipToPadding = false; setPadding(dp(12), dp(6), dp(12), dp(10))
            val caja = LinearLayout(app.textos).apply {
                orientation = LinearLayout.VERTICAL; elevation = dp(8).toFloat(); tag = "caja"
                background = fondo(if (oscuro) 0xFF1A2220.toInt() else 0xFFFFFFFF.toInt(), 22)
                setPadding(dp(18), dp(12), dp(14), dp(12))
                addView(TextView(app.textos).apply { tag = "detalle"; textSize = 13f; setTextColor(tinta and 0xB3FFFFFF.toInt()); maxLines = 2 })
                addView(TextView(app.textos).apply { tag = "principal"; textSize = 17f; setTextColor(tinta); maxLines = 14; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
                addView(LinearLayout(app.textos).apply { tag = "botones"; orientation = LinearLayout.VERTICAL })
                // tocar la tarjeta la cierra, cuando no está preguntando nada
                setOnClickListener { if (app.haySesion && app.sesion.pendiente == null && !app.sesion.ocupado) { aviso = null; mano.removeCallbacks(recoge); recoge.run() } }
            }
            addView(caja, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            val lp = WindowManager.LayoutParams(
                MATCH_PARENT, WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP }
            try { wm.addView(this, lp) } catch (_: WindowManager.BadTokenException) { return }
            tarjeta = this
        }
        marco.findViewWithTag<TextView>("detalle").apply { text = detalle; visibility = if (detalle.isEmpty() || detalle == principal) View.GONE else View.VISIBLE }
        marco.findViewWithTag<TextView>("principal").apply { if (text.toString() != principal) text = principal; visibility = if (principal.isEmpty()) View.GONE else View.VISIBLE }
        val botones = marco.findViewWithTag<LinearLayout>("botones")
        if (botones.tag2 != p) {
            botones.tag2 = p
            botones.removeAllViews()
            fun fila(vararg b: View) = LinearLayout(app.textos).apply { gravity = Gravity.END; b.forEach { addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)).apply { marginStart = dp(8); topMargin = dp(8) }) } }
            when (p) {
                is Pendiente.Confirmar -> botones.addView(fila(tecla(s(R.string.no), false) { se!!.descarta() }, tecla(s(R.string.si_hazlo), true) { se!!.confirma() }))
                is Pendiente.Elegir -> {
                    p.opciones.take(5).forEach { c -> botones.addView(tecla("${c.nombre}  ${c.telefono}", false) { se!!.elige(c) }, LinearLayout.LayoutParams(MATCH_PARENT, dp(48))) }
                    botones.addView(fila(tecla(s(R.string.ninguno), false) { se!!.descarta() }))
                }
                is Pendiente.Dato, is Pendiente.Quien -> botones.addView(fila(tecla(s(R.string.cancelar), false) { se!!.descarta() }))
                null -> Unit
            }
        }
    }

    private var View.tag2: Any?
        get() = getTag(R.id.burbuja_pendiente)
        set(v) = setTag(R.id.burbuja_pendiente, v)

    /** Solo en la versión de pruebas: como si se le hubiera dicho [texto] a la burbuja. */
    fun dicho(texto: String) {
        activa = true; escondida = false
        pon()
        val se = app.sesion
        observa()
        app.ambito.launch {
            snapshotFlow { se.estado }.first { it != Estado.CARGANDO }
            se.dichoEnBurbuja(texto)
        }
    }

    fun cierra() { mano.removeCallbacksAndMessages(null); trabajo?.cancel(); trabajo = null; quita() }
}

/** El círculo con cinco barras: quietas dibujan el icono de la app; al escuchar o contestar siguen a la voz. */
private class Ondas(ctx: Context, private val bandas: () -> FloatArray?, private val fase: () -> Fase) : View(ctx) {
    private val pincel = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private val reposo = floatArrayOf(.34f, .62f, .92f, .62f, .34f)
    private val alto = FloatArray(5) { reposo[it] }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = 27 * d
        val f = fase()
        val color = when (f) { Fase.PENSANDO -> 0xFF3FB8E8.toInt(); Fase.ACTUANDO -> 0xFF8E6CF0.toInt(); else -> 0xFF4DE6C8.toInt() }
        pincel.style = Paint.Style.FILL; pincel.color = 0x33000000; c.drawCircle(cx, cy + 1.5f * d, r + 1.5f * d, pincel)
        pincel.color = if (f == Fase.QUIETA) 0xE60A1513.toInt() else 0xFF0A1513.toInt(); c.drawCircle(cx, cy, r, pincel)
        pincel.style = Paint.Style.STROKE; pincel.strokeWidth = 1.5f * d; pincel.color = (color and 0x00FFFFFF) or (if (f == Fase.QUIETA) 0x66000000 else 0xCC000000.toInt())
        c.drawCircle(cx, cy, r - d, pincel)
        val b = bandas()
        val t = SystemClock.uptimeMillis() / 1000f
        pincel.strokeWidth = 4.2f * d; pincel.strokeCap = Paint.Cap.ROUND; pincel.color = color
        for (i in 0 until 5) {
            val meta = when (f) {
                Fase.QUIETA -> reposo[i]
                Fase.ESCUCHANDO, Fase.RESPONDIENDO -> if (b == null || b.isEmpty()) .2f else {
                    // cinco trozos del espectro, del grave al agudo, con el centro más alto como en el icono
                    val n = b.size / 5
                    var m = 0f
                    for (k in 0 until n) m = max(m, b[i * n + k])
                    (.16f + m * 1.25f * (.6f + .4f * reposo[i])).coerceAtMost(1f)
                }
                else -> .28f + .5f * (.5f + .5f * sin(t * 5f - i * .8f))
            }
            alto[i] += (meta - alto[i]) * .35f
            val h = alto[i] * r * 1.05f
            val x = cx + (i - 2) * 7.6f * d
            c.drawLine(x, cy - h / 2, x, cy + h / 2, pincel)
        }
        if (f != Fase.QUIETA || alto.indices.any { kotlin.math.abs(alto[it] - reposo[it]) > .01f }) postInvalidateOnAnimation()
    }
}
