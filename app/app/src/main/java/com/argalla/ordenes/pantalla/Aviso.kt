package com.argalla.ordenes.pantalla

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.argalla.ordenes.R
import kotlinx.coroutines.CompletableDeferred

/** La tarjeta que flota mientras el agente trabaja: dice qué hace, deja pararlo y pregunta antes de lo serio. */
class Tarjeta(private val servicio: AccessibilityService, private val textos: Context, private val alParar: () -> Unit) : com.argalla.ordenes.ejecutar.Interlocutor {
    private val wm = servicio.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val oscuro = textos.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val tinta = if (oscuro) 0xFFE3E9E5.toInt() else 0xFF17201D.toInt()
    private val realce = if (oscuro) 0xFF7FD6C0.toInt() else 0xFF0B5D4E.toInt()
    private var puesta: View? = null
    private var respuesta: CompletableDeferred<String?>? = null
    private var esperando = false

    /** Solo para el examen: qué está esperando la tarjeta («confirmar» o «pregunta» y el texto), y la última respuesta final. */
    var espera: Pair<String, String>? = null; private set
    var ultimoFinal: String? = null; private set

    /** Solo para el examen: contestar como lo haría el dueño con los botones (null = No / Parar). */
    fun respondeExamen(r: String?) { respuesta?.complete(r) }

    private fun dp(n: Int) = (n * textos.resources.displayMetrics.density).toInt()
    private fun fondo(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    private fun texto(t: String, negrita: Boolean = false) = TextView(textos).apply {
        text = t; textSize = 16f; setTextColor(tinta); maxLines = 8
        if (negrita) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun boton(id: Int, lleno: Boolean, alPulsar: () -> Unit) = Button(textos).apply {
        setText(id); isAllCaps = false; textSize = 16f; stateListAnimator = null; minHeight = dp(48)
        background = if (lleno) fondo(realce, 24) else null
        setTextColor(if (!lleno) realce else if (oscuro) 0xFF00382D.toInt() else 0xFFFFFFFF.toInt())
        setPadding(dp(20), 0, dp(20), 0)
        setOnClickListener { alPulsar() }
    }

    private val bloqueado get() = (servicio.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked

    /** Con el teléfono bloqueado no se enseña nada encima: se vería sobre la pantalla de bloqueo. */
    private fun pon(escribible: Boolean, dentro: LinearLayout.() -> Unit) {
        quita()
        if (bloqueado) return
        val caja = LinearLayout(textos).apply {
            orientation = LinearLayout.VERTICAL; elevation = dp(8).toFloat()
            background = fondo(if (oscuro) 0xFF1A2220.toInt() else 0xFFFFFFFF.toInt(), 22)
            setPadding(dp(18), dp(12), dp(12), dp(12)); dentro()
        }
        val marco = LinearLayout(textos).apply { clipToPadding = false; setPadding(dp(12), dp(6), dp(12), dp(10)); addView(caja, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        val p = WindowManager.LayoutParams(
            MATCH_PARENT, WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // la pantalla se queda encendida mientras el agente trabaja; mientras espera una respuesta, no (así se puede bloquear sola)
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or (if (esperando) 0 else WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) or if (escribible) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP }
        // la conexión con Android se ha quedado vieja (pasa tras actualizar la app): hay que volver a dar el permiso
        try { wm.addView(marco, p) } catch (_: WindowManager.BadTokenException) { throw com.argalla.ordenes.ejecutar.SinPermisoPantalla() }
        puesta = marco
        caja.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
    }

    private fun fila(vararg b: View) = LinearLayout(textos).apply { gravity = Gravity.END; b.forEach { addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)).apply { marginStart = dp(8); topMargin = dp(8) }) } }

    override fun progreso(t: String) {
        (puesta?.findViewWithTag<TextView>("progreso"))?.let { it.text = t; return }
        pon(false) {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(texto(t).apply { tag = "progreso"; maxLines = 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(boton(R.string.parar, true, alParar), LinearLayout.LayoutParams(WRAP_CONTENT, dp(48)).apply { marginStart = dp(12) })
        }
    }

    /** Con el teléfono bloqueado es «no»; sin respuesta en dos minutos, también. */
    override suspend fun confirma(t: String): Boolean {
        if (bloqueado) return false
        val r = CompletableDeferred<String?>().also { respuesta = it }
        esperando = true
        pon(false) { addView(texto(t, true)); addView(fila(boton(R.string.no, false) { r.complete(null) }, boton(R.string.si_hazlo, true) { r.complete("si") })) }
        esperando = false
        espera = "confirmar" to t
        return try { kotlinx.coroutines.withTimeoutOrNull(120_000) { r.await() } != null && !bloqueado } finally { espera = null; quita() }
    }

    override suspend fun pregunta(t: String): String? {
        if (bloqueado) return null
        val r = CompletableDeferred<String?>().also { respuesta = it }
        esperando = true
        pon(true) {
            val campo = EditText(textos).apply { setTextColor(tinta); textSize = 16f; hint = textos.getString(R.string.tu_respuesta); setHintTextColor(tinta and 0x99FFFFFF.toInt()) }
            addView(texto(t, true)); addView(campo)
            addView(fila(boton(R.string.parar, false) { r.complete(null) }, boton(R.string.enviar, true) { campo.text.toString().trim().takeIf { it.isNotEmpty() }?.let { r.complete(it) } }))
        }
        esperando = false
        espera = "pregunta" to t
        return try { kotlinx.coroutines.withTimeoutOrNull(120_000) { r.await() }?.takeIf { !bloqueado } } finally { espera = null; quita() }
    }

    override fun final(t: String) {
        ultimoFinal = t
        pon(false) { addView(texto(t)); addView(fila(boton(R.string.cerrar, true) { quita() })) }
        puesta?.postDelayed({ quita() }, 15_000)
    }

    override fun quita() { puesta?.let { try { wm.removeViewImmediate(it) } catch (_: IllegalArgumentException) { } }; puesta = null }
}
