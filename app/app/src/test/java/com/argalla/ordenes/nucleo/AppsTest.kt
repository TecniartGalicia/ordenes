package com.argalla.ordenes.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppsTest {
    private val google = AppInstalada("Calendar", "com.google.android.calendar")
    private val simple = AppInstalada("Calendar", "com.simplemobiletools.calendar.pro")
    private val apps = listOf(
        google, simple,
        AppInstalada("WhatsApp", "com.whatsapp"), AppInstalada("WhatsApp Business", "com.whatsapp.w4b"),
        AppInstalada("Markor", "net.gsantner.markor"), AppInstalada("Tasks", "org.tasks"),
        AppInstalada("Clock", "com.google.android.deskclock"),
    )

    @Test fun dosAppsConElMismoNombreLlevanPistaDelPaquete() {
        val n = Apps.nombres(apps)
        assertEquals(true, "Calendar (simplemobiletools calendar pro)" in n)
        assertEquals(true, "Calendar (calendar)" in n)
        assertEquals(true, "Markor" in n)
    }

    @Test fun elNombreCompletoEligeLaAppPorSuPaquete() {
        assertEquals(simple, Apps.elige("Simple Calendar Pro", apps))
        assertEquals(simple, Apps.elige("Calendar (simplemobiletools calendar pro)", apps))
        assertEquals(google, Apps.elige("Calendar (calendar)", apps))
    }

    @Test fun dosAppsQueEncajanIgualNoSeEligeNingunaAlAzar() {
        assertNull(Apps.elige("Calendar", apps))
        val bancos = listOf(AppInstalada("Banco Santander", "es.bancosantander.apps"), AppInstalada("Banco Sabadell", "com.bancsabadell.wallet"))
        assertNull(Apps.elige("el banco", bancos))
        assertEquals("es.bancosantander.apps", Apps.elige("el banco santander", bancos)?.paquete)
    }

    @Test fun laAppDeSeQuitaAunqueVayaTrasElArticulo() {
        val l = listOf(AppInstalada("VLC", "org.videolan.vlc"), AppInstalada("ING España", "www.ingdirect.nativeframe"))
        assertEquals("org.videolan.vlc", Apps.elige("la app de VLC", l)?.paquete)
        assertEquals("www.ingdirect.nativeframe", Apps.elige("la aplicación de ING", l)?.paquete)
    }

    @Test fun elPrincipioDelNombreSoloSiSeAdmite() {
        val l = listOf(AppInstalada("Photoshop Express", "com.adobe.psmobile"))
        assertEquals("com.adobe.psmobile", Apps.elige("photos", l)?.paquete)
        assertNull(Apps.elige("photos", l, prefijo = false))
    }

    @Test fun nombreExactoAntesQueParecido() {
        assertEquals("com.whatsapp", Apps.elige("WhatsApp", apps)?.paquete)
        assertEquals("com.whatsapp.w4b", Apps.elige("WhatsApp Business", apps)?.paquete)
        assertEquals("org.tasks", Apps.elige("la app de Tasks", apps)?.paquete)
        assertEquals("org.tasks", Apps.elige("tasks app", apps)?.paquete)
        assertEquals("net.gsantner.markor", Apps.elige("mark", apps)?.paquete)
    }

    @Test fun loQueNoEsUnaAppNoAbreNada() {
        assertNull(Apps.elige("stopwatch", apps))
        assertNull(Apps.elige("", apps))
    }
}
