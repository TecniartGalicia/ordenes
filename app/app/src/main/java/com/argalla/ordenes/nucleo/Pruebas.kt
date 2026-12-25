package com.argalla.ordenes.nucleo

/**
 * Las puertas de prueba: órdenes mandadas por adb y registro encendido de fábrica. Ninguna puede abrirla una app instalada:
 * la llave es el valor de la propiedad del sistema [PROPIEDAD], que solo se pone por cable
 * (`adb shell setprop debug.ordenes.pruebas 1`) y se borra al reiniciar el teléfono.
 */
object Pruebas {
    const val PROPIEDAD = "debug.ordenes.pruebas"

    private fun puesta(llave: () -> String) = llave().trim() == "1"

    /** Órdenes por intent a la pantalla principal: solo la versión de depuración, y con la llave puesta. */
    fun porIntent(tipo: String, llave: () -> String): Boolean = tipo == "debug" && puesta(llave)

    /** Órdenes por difusión de adb: solo las versiones depurables, y con la llave puesta. */
    fun porDifusion(depurable: Boolean, llave: () -> String): Boolean = depurable && puesta(llave)

    /**
     * Si el registro viene encendido sin que nadie lo haya tocado: en la versión de pruebas del dueño, o con la llave puesta.
     * En las demás viene apagado y lo enciende quien quiera en su pantalla.
     */
    fun registroDeFabrica(tipo: String, llave: () -> String): Boolean = tipo == "pruebas" || puesta(llave)

    /**
     * Si se usan los modelos dejados en la carpeta compartida de la app (`Android/data/…/files`). Desde Android 11 ninguna otra app
     * llega a esa carpeta; en Android 9 y 10 sí, con el permiso de almacenamiento, y podría cambiar un modelo por otro: ahí solo
     * valen con la llave puesta.
     */
    fun ficherosDeFuera(sdk: Int, llave: () -> String): Boolean = sdk >= 30 || puesta(llave)
}
