package com.argalla.ordenes.pantalla

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.argalla.ordenes.MainActivity

/**
 * Formas de llamar a la burbuja desde cualquier sitio que tiene cualquier Android, sea de la marca que sea:
 * un botón en el panel rápido y el gesto del asistente del teléfono (mantener inicio, deslizar desde la esquina o el botón lateral).
 */
class TejaBurbuja : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }
    }

    override fun onClick() {
        val s = ServicioPantalla.activo
        if (s == null || isLocked) return abreApp()
        s.cierraPanel()
        s.llamaBurbuja(450)
    }

    @Suppress("DEPRECATION")
    private fun abreApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        else startActivityAndCollapse(i)
    }
}

/** Lo que abre Android cuando «Órdenes» es el asistente del teléfono: no enseña nada, llama a la burbuja y se quita. */
class Asistente : Activity() {
    /**
     * ¿Lo ha lanzado el sistema (el gesto del asistente)? Otra app instalada no puede poner el teléfono a escuchar.
     * Desde Android 14 lo dice el propio sistema (`launchedFromPackage`, que no se puede falsear) y quien te lanza siempre es visible.
     * Antes no hay forma segura: se rechaza si la intención trae un «referrer» puesto a mano y si no, se mira el que hay.
     */
    private fun delSistema(): Boolean {
        val quien: String? = if (android.os.Build.VERSION.SDK_INT >= 34) launchedFromPackage else {
            if (intent.hasExtra(Intent.EXTRA_REFERRER) || intent.hasExtra(Intent.EXTRA_REFERRER_NAME)) return false
            referrer?.host
        }
        // sin dato (lo lanza el propio sistema sin paquete): vale. Una app instalada no puede dejarlo vacío desde Android 14
        if (quien == null || quien == "android" || quien == packageName) return true
        val sistema = runCatching { packageManager.getApplicationInfo(quien, 0).flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
        if (!sistema) (application as com.argalla.ordenes.App).registro.apunta("ASISTENTE", "rechazado: lo lanzó $quien, que no es del sistema")
        return sistema
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!delSistema()) { finish(); return }
        val s = ServicioPantalla.activo
        if (s != null) s.llamaBurbuja(350) else startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
