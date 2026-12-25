package com.argalla.ordenes.ejecutar

import android.Manifest
import android.app.NotificationManager
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.PhoneNumberUtils
import android.view.KeyEvent
import com.argalla.ordenes.R
import com.argalla.ordenes.memoria.Clase
import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.nucleo.Apps
import com.argalla.ordenes.nucleo.AppInstalada
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Comprobador
import com.argalla.ordenes.nucleo.Tiempos
import com.argalla.ordenes.pantalla.ServicioAvisos
import com.argalla.ordenes.pantalla.ServicioPantalla
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Calendar
import java.util.Locale

sealed interface Resultado {
    /** [reservado]: el texto sale de una app reservada (banco, pagos, contraseñas): se enseña, pero no se apunta en ningún sitio. */
    /** [vacio]: era una búsqueda en la pantalla y no estaba (quien la pidió puede probar en internet). */
    data class Hecho(val texto: String, val reservado: Boolean = false, val vacio: Boolean = false) : Resultado
    data class Error(val texto: String, val reservado: Boolean = false) : Resultado

    /** Hace falta un permiso o un servicio: la pantalla principal sabe pedirlo. */
    data class Permiso(val cual: String, val texto: String) : Resultado
    data class Elige(val texto: String, val opciones: List<Contacto>) : Resultado

    /** Una palabra propia que todavía no sabe («mamá», «el gimnasio»): se pregunta una vez y se aprende. */
    data class Quien(val texto: String, val dicho: String, val clase: Clase) : Resultado

    /** No hay un camino directo: tiene que hacerlo el agente, tocando la pantalla. */
    data object EnPantalla : Resultado
}

data class Contacto(val nombre: String, val telefono: String, val correo: String = "")

/** Datos que pone la app (no el modelo) al confirmar: a qué aviso se responde y qué rótulo se aceptó pulsar. */
const val A_QUIEN = "_aviso"
const val A_ROTULO = "_rotulo"

private val SITIOS_PROPIOS = setOf(
    "casa", "trabajo", "curro", "oficina", "gimnasio", "gym", "colegio", "cole", "escuela", "instituto", "universidad", "facultad", "guarderia",
    "home", "work", "office", "school", "college", "university", "daycare",
)

/**
 * Hace en el teléfono lo que ya está comprobado (y confirmado si hacía falta). Si algo no se puede, lo dice.
 * [porQueNoAgente]: null si el agente puede hacer algo ahora; si no, por qué. Lo que no tiene camino directo se abre para el dueño.
 */
class Ejecutor(private val ctx: Context, private val almacen: Almacen, private val memoriaDe: () -> Memoria, private val porQueNoAgente: () -> Resultado?) {
    /** La memoria de quien da la orden ahora. */
    private val memoria get() = memoriaDe()
    private fun agenteListo() = porQueNoAgente() == null
    private fun s(id: Int, vararg a: Any) = (ctx.applicationContext as com.argalla.ordenes.App).textos.getString(id, *a)
    private fun tiene(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private val audio get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pideAccesibilidad get() = Resultado.Permiso("accesibilidad", s(R.string.falta_accesibilidad))
    private val pideAvisos get() = Resultado.Permiso("avisos", s(R.string.falta_avisos))

    private fun lanza(i: Intent, hecho: String): Resultado = try {
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Resultado.Hecho(hecho)
    } catch (_: ActivityNotFoundException) {
        Resultado.Error(s(R.string.sin_app))
    } catch (_: SecurityException) {
        Resultado.Error(s(R.string.sin_app))
    }

    private fun ver(uri: String, hecho: String) = lanza(Intent(Intent.ACTION_VIEW, Uri.parse(uri)), hecho)
    private fun busca(q: String) = lanza(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q), s(R.string.h_buscando, q))
    private fun mapa(q: String) = ver("geo:0,0?q=" + Uri.encode(q), s(R.string.h_mapa, q))
    private fun dia(m: com.argalla.ordenes.nucleo.Momento) = m.fecha.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
    private fun hora(t: java.time.LocalTime) = t.format(DateTimeFormatter.ofPattern("HH:mm"))

    suspend fun ejecuta(a: Accion, orden: String): Resultado = when (a.nombre) {
        "create_alarm" -> alarma(a)
        "cancel_alarm" -> a["time"]?.let { Tiempos.momento(it, LocalDateTime.now())?.hora }.let { h ->
            lanza(
                Intent(AlarmClock.ACTION_DISMISS_ALARM).apply {
                    if (h != null) {
                        putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME)
                        putExtra(AlarmClock.EXTRA_HOUR, h.hour % 12).putExtra(AlarmClock.EXTRA_MINUTES, h.minute).putExtra(AlarmClock.EXTRA_IS_PM, h.hour >= 12)
                    }
                },
                s(R.string.h_reloj_cancelar),
            )
        }
        "show_alarms" -> lanza(Intent(AlarmClock.ACTION_SHOW_ALARMS), s(R.string.h_alarmas))
        "set_timer" -> {
            val d = Tiempos.duracion(a["duration"].orEmpty())
            if (d == null || d > Duration.ofHours(24)) Resultado.Error(s(R.string.no_entiendo_tiempo, a["duration"].orEmpty()))
            else lanza(
                Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, d.seconds.toInt()).putExtra(AlarmClock.EXTRA_MESSAGE, a["label"].orEmpty()).putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                s(R.string.h_temporizador, a["duration"].orEmpty()),
            )
        }
        "create_event" -> evento(a)
        "show_calendar", "delete_event" -> {
            val m = a["when"]?.let { Tiempos.momento(it, LocalDateTime.now()) }
            val ms = (m?.fechaHora() ?: LocalDateTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            lanza(
                Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(ms.toString()).build()),
                s(if (a.nombre == "delete_event") R.string.h_borrar_evento else R.string.h_calendario),
            )
        }
        "show_time" -> if (a["place"] != null) busca(orden) else {
            val m = a["when"]?.let { Tiempos.momento(it, LocalDateTime.now()) }
            Resultado.Hecho(if (m != null && m.fecha != LocalDateTime.now().toLocalDate()) dia(m) else s(R.string.h_hora, hora(java.time.LocalTime.now()), LocalDateTime.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))))
        }
        "play_media" -> lanza(
            Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, a["query"].orEmpty()).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").apply {
                a["app"]?.let { buscaApp(it) }?.let { setPackage(it.second) }
            },
            s(R.string.h_poniendo, a["query"] ?: s(R.string.musica)),
        )
        "media_control" -> {
            tecla(when (a["action"]) { "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY; "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS })
            Resultado.Hecho(s(R.string.hecho))
        }
        "whats_playing" -> ServicioAvisos.activo?.let { v -> Resultado.Hecho(v.sonando() ?: s(R.string.nada_suena)) } ?: pideAvisos
        "volume" -> volumen(a)
        "send_message" -> mensaje(a)
        "send_email" -> {
            val c = if (a["to"].orEmpty().contains("@") || !tiene(Manifest.permission.READ_CONTACTS)) null else contactos(a["to"].orEmpty(), correo = true).firstOrNull()
            lanza(
                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(c?.correo ?: a["to"].orEmpty().takeIf { "@" in it }.orEmpty()))).putExtra(Intent.EXTRA_TEXT, a["body"].orEmpty()),
                s(R.string.h_correo),
            )
        }
        "read_messages", "read_email" -> leeAvisos(a)
        "reply" -> {
            val sv = ServicioAvisos.activo
            // a quien se enseñó al confirmar, no al último que haya llegado
            val u = a[A_QUIEN]?.let { sv?.conRespuesta(it) }
            when {
                sv == null -> pideAvisos
                u == null -> Resultado.Error(s(R.string.sin_mensaje_que_responder))
                sv.responde(u, a["text"].orEmpty()) -> Resultado.Hecho(s(R.string.h_respondido, u.quien))
                else -> Resultado.Error(s(R.string.no_se_pudo))
            }
        }
        "make_call" -> llama(a)
        "add_contact" -> lanza(
            Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).putExtra(ContactsContract.Intents.Insert.NAME, a["name"].orEmpty()).apply {
                val n = a["number"].orEmpty()
                if ("@" in n) putExtra(ContactsContract.Intents.Insert.EMAIL, n) else putExtra(ContactsContract.Intents.Insert.PHONE, n)
            },
            s(R.string.h_contacto),
        )
        "find_contact" -> if (!tiene(Manifest.permission.READ_CONTACTS)) Resultado.Permiso(Manifest.permission.READ_CONTACTS, s(R.string.falta_contactos))
        else contactos(a["name"].orEmpty()).let { l -> if (l.isEmpty()) Resultado.Error(s(R.string.sin_contacto, a["name"].orEmpty())) else Resultado.Hecho(l.take(5).joinToString("\n") { "${it.nombre}: ${it.telefono}" }) }
        "take_photo" -> camara(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, a["camera"])
        "record_video" -> camara(MediaStore.INTENT_ACTION_VIDEO_CAMERA, a["camera"])
        "create_note" -> { almacen.nota(a["text"].orEmpty()); Resultado.Hecho(s(R.string.h_nota, a["text"].orEmpty())) }
        "show_notes" -> almacen.notas(a["query"]).let { if (it.isEmpty()) Resultado.Error(s(R.string.sin_notas)) else Resultado.Hecho(it.joinToString("\n") { n -> "· $n" }) }
        "add_to_list" -> { val l = almacen.mete(a["list"], a["item"].orEmpty()); Resultado.Hecho(s(R.string.h_en_lista, a["item"].orEmpty(), l)) }
        "remove_from_list" -> if (almacen.saca(a["list"], a["item"].orEmpty())) Resultado.Hecho(s(R.string.h_fuera_lista, a["item"].orEmpty())) else Resultado.Error(s(R.string.no_esta_en_lista, a["item"].orEmpty()))
        "create_list" -> { almacen.crea(a["list"].orEmpty()); Resultado.Hecho(s(R.string.h_lista_creada, a["list"].orEmpty())) }
        "show_list" -> almacen.lista(a["list"]).let { (n, l) -> Resultado.Hecho(if (l.isEmpty()) s(R.string.lista_vacia, n) else n + "\n" + l.joinToString("\n") { "· $it" }) }
        "show_weather", "web_search" -> busca(a["query"]?.takeIf { it.isNotBlank() } ?: com.argalla.ordenes.nucleo.Contexto.queBuscar(orden))
        "navigate" -> sitio(a["place"].orEmpty()) { lugar, dicho -> ver("google.navigation:q=" + Uri.encode(lugar), s(R.string.h_ruta, dicho)).let { if (it is Resultado.Error) mapa(lugar) else it } }
        // «al gimnasio» puede ser el más cercano o el tuyo: si ya se sabe cuál es el tuyo, se va a ese; si no, se busca, sin preguntar
        "find_nearby" -> memoria.palabra(Clase.SITIO, a["query"].orEmpty())?.takeIf { a["place"] == null }?.let { ver("google.navigation:q=" + Uri.encode(it), s(R.string.h_ruta, a["query"].orEmpty())) }
            ?: mapa(listOfNotNull(a["query"], a["place"]).joinToString(" "))
        "show_traffic" -> a["place"]?.let { p -> sitio(p) { lugar, _ -> mapa(lugar) } } ?: ver("geo:0,0?z=13", s(R.string.h_trafico))
        "open_app" -> a["app"].orEmpty().let { dicho -> abrePaquete(buscaApp(dicho, prefijo = false)) ?: appComun(dicho) ?: abrePaquete(buscaApp(dicho)) ?: Resultado.Error(s(R.string.app_no_instalada, dicho)) }
        "toggle" -> interruptor(a["setting"].orEmpty(), a["state"] == "on")
        "brightness" -> brillo(a)
        "show_battery" -> (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).let { Resultado.Hecho(s(if (it.isCharging) R.string.h_bateria_cargando else R.string.h_bateria, it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))) }
        "open_settings" -> lanza(Intent(ajuste(a["section"].orEmpty())), s(R.string.h_ajustes))
        "take_screenshot", "lock_screen", "press", "type_text", "scroll", "go", "read_screen" -> pantalla(a)
        "cancel" -> Resultado.Hecho(s(R.string.h_cancelado))
        "phone_info" -> datosDelTelefono(a["what"])
        "chat" -> Resultado.Hecho(s(R.string.h_charla))
        "screen_task" -> Resultado.EnPantalla
        else -> Resultado.Error(s(R.string.no_se_pudo))
    }

    private fun alarma(a: Accion): Resultado {
        val m = Tiempos.momento(a["time"].orEmpty(), LocalDateTime.now())
        val h = m?.hora ?: return Resultado.Error(s(R.string.no_entiendo_hora, a["time"].orEmpty()))
        // El reloj de Android solo entiende «la próxima vez que sea esa hora». Más allá, va al calendario.
        if (m.dias.isEmpty() && m.fechaHora() > LocalDateTime.now().plusHours(24)) return evento(Accion("create_event", mapOf("title" to (a["label"] ?: s(R.string.alarma)), "when" to a["time"].orEmpty())))
        return lanza(
            Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h.hour).putExtra(AlarmClock.EXTRA_MINUTES, h.minute).putExtra(AlarmClock.EXTRA_SKIP_UI, true).apply {
                a["label"]?.let { putExtra(AlarmClock.EXTRA_MESSAGE, it) }
                if (m.dias.isNotEmpty()) putExtra(AlarmClock.EXTRA_DAYS, ArrayList(m.dias.map { if (it.value == 7) Calendar.SUNDAY else it.value + 1 }))
            },
            s(R.string.h_alarma, hora(h)),
        )
    }

    private fun evento(a: Accion): Resultado {
        val m = Tiempos.momento(a["when"].orEmpty(), LocalDateTime.now(), tardePorDefecto = true) ?: return Resultado.Error(s(R.string.no_entiendo_hora, a["when"].orEmpty()))
        val ini = m.fechaHora().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return lanza(
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, a["title"].orEmpty())
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ini).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, ini + 3_600_000).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, m.hora == null),
            s(R.string.h_evento, a["title"].orEmpty(), dia(m)),
        )
    }

    private fun tecla(k: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k))
    }

    private fun volumen(a: Accion): Resultado {
        val canal = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(canal)
        val pct = a["amount"]?.let(Tiempos::porcentaje)
        when (a["direction"]) {
            "mute" -> {
                audio.adjustStreamVolume(canal, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                try { audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE } catch (_: SecurityException) { }
            }
            "unmute" -> {
                audio.adjustStreamVolume(canal, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                try { audio.ringerMode = AudioManager.RINGER_MODE_NORMAL } catch (_: SecurityException) { }
            }
            else -> if (pct != null) audio.setStreamVolume(canal, Math.round(max * pct / 100f), AudioManager.FLAG_SHOW_UI)
            else repeat(maxOf(1, max / 8)) { audio.adjustStreamVolume(canal, if (a["direction"] == "up") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
        }
        return Resultado.Hecho(s(R.string.h_volumen, 100 * audio.getStreamVolume(canal) / max))
    }

    private fun brillo(a: Accion): Resultado {
        if (!Settings.System.canWrite(ctx)) return Resultado.Permiso("ajustes", s(R.string.falta_ajustes))
        val r = ctx.contentResolver
        val actual = Settings.System.getInt(r, Settings.System.SCREEN_BRIGHTNESS, 128)
        val n = a["amount"]?.let(Tiempos::porcentaje)?.let { it * 255 / 100 } ?: (actual + if (a["direction"] == "up") 60 else -60)
        Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS, n.coerceIn(8, 255))
        return Resultado.Hecho(s(R.string.hecho))
    }

    private fun interruptor(que: String, on: Boolean): Resultado = when (que) {
        "flashlight" -> {
            val c = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = c.cameraIdList.firstOrNull { c.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            if (id == null) Resultado.Error(s(R.string.sin_linterna))
            else try { c.setTorchMode(id, on); Resultado.Hecho(s(if (on) R.string.h_encendida else R.string.h_apagada)) } catch (_: Exception) { Resultado.Error(s(R.string.no_se_pudo)) }
        }
        "do_not_disturb" -> {
            val n = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!n.isNotificationPolicyAccessGranted) Resultado.Permiso("no_molestar", s(R.string.falta_no_molestar))
            else { n.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL); Resultado.Hecho(s(R.string.hecho)) }
        }
        "auto_rotate" -> if (!Settings.System.canWrite(ctx)) Resultado.Permiso("ajustes", s(R.string.falta_ajustes))
        else { Settings.System.putInt(ctx.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0); Resultado.Hecho(s(R.string.hecho)) }
        // Android no deja a las apps cambiar estos. El agente sí puede pulsar el interruptor; sin él, se abre justo delante
        else -> if (agenteListo()) Resultado.EnPantalla else lanza(
            Intent(
                when (que) {
                    "wifi" -> if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
                    "mobile_data" -> if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_DATA_ROAMING_SETTINGS
                    "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                    "airplane_mode" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
                    "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                    "dark_mode" -> Settings.ACTION_DISPLAY_SETTINGS
                    "battery_saver" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                    else -> Settings.ACTION_WIRELESS_SETTINGS
                },
            ),
            s(R.string.h_interruptor),
        )
    }

    private fun ajuste(seccion: String): String {
        val t = Comprobador.llano(seccion)
        fun hay(vararg p: String) = p.any { it in t }
        return when {
            hay("wifi", "wi fi") -> Settings.ACTION_WIFI_SETTINGS
            hay("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            hay("pantalla", "display") -> Settings.ACTION_DISPLAY_SETTINGS
            hay("sonido", "sound") -> Settings.ACTION_SOUND_SETTINGS
            hay("bateria", "battery") -> Intent.ACTION_POWER_USAGE_SUMMARY
            hay("notific") && Build.VERSION.SDK_INT >= 33 -> Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS
            hay("privacidad", "privacy") -> Settings.ACTION_PRIVACY_SETTINGS
            hay("accesib", "accessib") -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            hay("aplicacion", "app") -> Settings.ACTION_APPLICATION_SETTINGS
            hay("almacen", "storage") -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            hay("seguridad", "security") -> Settings.ACTION_SECURITY_SETTINGS
            hay("ubicacion", "location") -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            hay("idioma", "language") -> Settings.ACTION_LOCALE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
    }

    private fun camara(accion: String, cual: String?) = lanza(
        Intent(accion).apply {
            if (cual != null) {
                putExtra("android.intent.extras.CAMERA_FACING", if (cual == "front") 1 else 0)
                putExtra("android.intent.extras.LENS_FACING_FRONT", if (cual == "front") 1 else 0)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", cual == "front")
            }
        },
        s(R.string.h_camara),
    )

    private fun instaladas(): List<AppInstalada> = ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .filter { it.activityInfo.packageName != ctx.packageName }.map { AppInstalada(it.loadLabel(ctx.packageManager).toString(), it.activityInfo.packageName) }

    fun nombresDeApps(): List<String> = Apps.nombres(instaladas()).take(150)

    private fun abrePaquete(app: Pair<String, String>?): Resultado? = app?.let { (n, p) ->
        ctx.packageManager.getLaunchIntentForPackage(p)?.let { lanza(if (p == "com.android.settings") it.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK) else it, s(R.string.h_abierta, n)) }
    }

    /** Nombre visible y paquete de la app que más se parece a lo dicho. */
    fun buscaApp(dicho: String, prefijo: Boolean = true): Pair<String, String>? {
        val a = Apps.elige(dicho, instaladas(), prefijo) ?: return null
        return a.nombre to a.paquete
    }

    /** «La cámara», «camera», «el navegador»: nombres corrientes que no dependen de cómo se llame la app ni del idioma del teléfono. */
    private fun appComun(dicho: String): Resultado? {
        val t = Comprobador.llano(dicho)
        fun hay(vararg p: String) = p.any { Regex("\\b$it\\b").containsMatchIn(t) }
        val i = when {
            hay("camara", "camera") -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            hay("calculadora", "calculator") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
            hay("calendario", "agenda", "calendar") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
            hay("galeria", "fotos", "gallery", "photos") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            hay("navegador", "browser", "internet") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
            hay("contactos", "contacts") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS)
            hay("mensajes", "messages", "sms") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING)
            hay("mapas", "mapa", "maps", "map") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS)
            hay("musica", "music") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC)
            hay("correo", "email", "mail") -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL)
            hay("reloj", "clock", "cronometro", "stopwatch", "temporizador", "timer", "alarma", "alarmas", "alarm", "alarms") -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            hay("telefono", "phone") -> Intent(Intent.ACTION_DIAL)
            hay("ajustes", "configuracion", "settings") -> Intent(Settings.ACTION_SETTINGS)
            else -> return null
        }
        return lanza(i, s(R.string.h_abierta, dicho)).takeIf { it is Resultado.Hecho }
    }

    /** «¿Qué versión de Android tengo?», «¿qué móvil es?», «¿cuánto espacio me queda?»: se contesta al momento, sin abrir Ajustes. */
    private fun datosDelTelefono(que: String?): Resultado = Resultado.Hecho(
        when (que) {
            "model" -> s(R.string.h_movil, Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}")
            "storage" -> android.os.StatFs(android.os.Environment.getDataDirectory().path).let { f ->
                fun gb(b: Long) = "%.0f".format(Locale.getDefault(), b / 1e9)
                s(R.string.h_espacio, gb(f.availableBytes), gb(f.totalBytes))
            }
            else -> s(R.string.h_android, Build.VERSION.RELEASE)
        },
    )

    private fun contactos(nombre: String, correo: Boolean = false): List<Contacto> {
        val q = Comprobador.llano(nombre).replace(Regex("^(a|al|el|la|mi|my|the) "), "")
        if (q.isEmpty()) return emptyList()
        val uri = if (correo) ContactsContract.CommonDataKinds.Email.CONTENT_URI else ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val col = if (correo) ContactsContract.CommonDataKinds.Email.ADDRESS else ContactsContract.CommonDataKinds.Phone.NUMBER
        val todos = ArrayList<Pair<Contacto, Boolean>>()
        ctx.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME, col, ContactsContract.Contacts.STARRED), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val v = c.getString(1) ?: continue
                todos += Contacto(c.getString(0).orEmpty(), if (correo) "" else v, if (correo) v else "") to (c.getInt(2) == 1)
            }
        }
        // el nombre exacto, o los que llevan lo dicho y los de apodo, con los favoritos primero
        return com.argalla.ordenes.nucleo.Agenda.encaja(q, todos, { it.first.nombre }, { it.second }).map { it.first }
            .distinctBy { it.nombre + (if (correo) it.correo else PhoneNumberUtils.normalizeNumber(it.telefono).takeLast(9)) }
    }

    private fun esTelefono(s: String) = s.count(Char::isDigit) >= 3 && s.all { it.isDigit() || it in " +-()." }

    /** Para contestar a «¿Quién es mamá?»: los contactos que encajan con lo dicho. */
    fun buscaContactos(nombre: String): List<Contacto> = if (tiene(Manifest.permission.READ_CONTACTS)) contactos(nombre) else emptyList()

    /** Teléfono de la persona, o el motivo por el que no hay uno claro. Nunca elige por su cuenta entre varios. */
    private fun resuelve(quien: String, nombre: String? = null): Pair<Contacto?, Resultado?> {
        // [nombre]: ya se eligió a la persona y [quien] es su número
        if (esTelefono(quien)) return Contacto(nombre ?: quien, quien) to null
        // palabra propia ya aprendida («mamá» → Carmen López y su número)
        memoria.palabra(Clase.PERSONA, quien)?.split('\u001F')?.takeIf { it.size == 2 }?.let { return Contacto(it[0], it[1]) to null }
        if (!tiene(Manifest.permission.READ_CONTACTS)) return null to Resultado.Permiso(Manifest.permission.READ_CONTACTS, s(R.string.falta_contactos))
        val l = contactos(quien)
        return when (l.size) {
            0 -> null to Resultado.Quien(s(R.string.quien_es, quien), quien, Clase.PERSONA)
            1 -> l[0] to null
            else -> null to Resultado.Elige(s(R.string.varios_contactos, quien), l.take(5))
        }
    }

    private fun llama(a: Accion): Resultado {
        val (c, problema) = resuelve(a["contact"].orEmpty(), a[com.argalla.ordenes.A_NOMBRE])
        if (c == null) return problema!!
        val emergencia = PhoneNumberUtils.normalizeNumber(c.telefono).length <= 3
        val directa = tiene(Manifest.permission.CALL_PHONE) && !emergencia
        return lanza(Intent(if (directa) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", c.telefono, null)), s(if (directa) R.string.h_llamando else R.string.h_marcado, c.nombre))
    }

    /** Sitios propios («casa», «el gimnasio»): su dirección aprendida, o se pregunta. El resto se busca tal cual. */
    private inline fun sitio(dicho: String, haz: (lugar: String, dicho: String) -> Resultado): Resultado {
        memoria.palabra(Clase.SITIO, dicho)?.let { return haz(it, dicho) }
        if (esSitioPropio(dicho)) return Resultado.Quien(s(R.string.que_direccion, dicho), dicho, Clase.SITIO)
        return haz(dicho, dicho)
    }

    private fun esSitioPropio(dicho: String): Boolean {
        val k = memoria.llave(dicho)
        return k in SITIOS_PROPIOS || k.startsWith("casa de ") || k.startsWith("casa del ") || Regex("^[a-z]+ s (house|place)$").matches(k)
    }

    private suspend fun mensaje(a: Accion): Resultado {
        val (c, problema) = resuelve(a["to"].orEmpty(), a[com.argalla.ordenes.A_NOMBRE])
        if (c == null) return problema!!
        val texto = a["text"].orEmpty()
        val clave = "send_message:" + Comprobador.llano(c.nombre)
        val dicha = Comprobador.llano(a["app"].orEmpty()).let { if (it == "wasap" || it == "whats app") "whatsapp" else it }
        // dicha a propósito: se anota, y a la segunda igual se convierte en costumbre; sin decir: la costumbre, si la hay
        if (dicha == "whatsapp" || dicha == "sms") memoria.anotaEleccion(clave, dicha, s(R.string.pref_mensajes, c.nombre, if (dicha == "sms") "SMS" else "WhatsApp"))
        val pedida = dicha.ifEmpty { memoria.preferencia(clave).orEmpty() }
        val whats = buscaApp("whatsapp")
        if (pedida.isNotEmpty() && pedida !in setOf("whatsapp", "wasap", "sms")) return porQueNoAgente() ?: Resultado.EnPantalla
        if (pedida == "sms" || (whats == null && pedida.isEmpty()))
            return lanza(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", c.telefono, null)).putExtra("sms_body", texto), s(R.string.h_sms, c.nombre))
        if (whats == null) return Resultado.Error(s(R.string.app_no_instalada, "WhatsApp"))
        val iso = Locale.getDefault().country.ifEmpty { "ES" }
        val numero = (PhoneNumberUtils.formatNumberToE164(c.telefono, iso) ?: PhoneNumberUtils.normalizeNumber(c.telefono)).removePrefix("+")
        val r = lanza(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$numero?text=" + Uri.encode(texto))).setPackage(whats.second), s(R.string.h_whatsapp, c.nombre))
        val p = ServicioPantalla.activo
        if (r is Resultado.Hecho && p != null) {
            repeat(12) {
                delay(500)
                if (p.pulsaId("com.whatsapp:id/send")) return Resultado.Hecho(s(R.string.h_enviado, c.nombre))
            }
        }
        return r
    }

    private fun leeAvisos(a: Accion): Resultado {
        val sv = ServicioAvisos.activo ?: return pideAvisos
        val de = a["from"]?.let(Comprobador::llano)
        val app = a["app"]?.let(Comprobador::llano)
        val l = sv.avisos().filter { x ->
            (de == null || de in Comprobador.llano(x.quien)) && (app == null || app in Comprobador.llano(x.app)) &&
                (a.nombre != "read_email" || Regex("gm|mail|outlook|correo").containsMatchIn(x.sbn.packageName))
        }
        // un aviso del banco («Bizum recibido…») se lee en voz alta, pero no se apunta
        val reservado = l.any { com.argalla.ordenes.nucleo.Guardia.esReservada(it.app, it.sbn.packageName) }
        return Resultado.Hecho(if (l.isEmpty()) s(R.string.sin_avisos) else com.argalla.ordenes.nucleo.Avisos.cuenta(
            l.map { com.argalla.ordenes.nucleo.AvisoLeido(it.app, it.quien, it.texto) },
            if ((ctx.applicationContext as com.argalla.ordenes.App).textos.resources.configuration.locales[0].language == "es") com.argalla.ordenes.nucleo.Idioma.ES else com.argalla.ordenes.nucleo.Idioma.EN,
        ), reservado)
    }

    private suspend fun pantalla(a: Accion): Resultado {
        val p = ServicioPantalla.activo ?: return pideAccesibilidad
        val ok = when (a.nombre) {
            "lock_screen" -> p.bloquea()
            "go" -> p.ve(a["where"].orEmpty())
            else -> {
                // estas actúan sobre la app que había detrás: si la nuestra está delante, primero se quita de en medio
                if (p.delante().nuestra) { p.ve("back"); delay(700) }
                when (a.nombre) {
                    "take_screenshot" -> p.captura()
                    "press" -> if (p.pulsa(a["target"].orEmpty(), a[A_ROTULO])) true else return Resultado.Error(s(R.string.no_veo, a["target"].orEmpty()))
                    "type_text" -> p.escribeEnFoco(a["text"].orEmpty())
                    "scroll" -> p.desliza(a["direction"].orEmpty())
                    // «léeme la pantalla»: si es de una app reservada, se lee en voz alta pero no se apunta
                    else -> return Resultado.Hecho(p.lee().ifEmpty { s(R.string.pantalla_sin_texto) }, p.delante().reservada)
                }
            }
        }
        return if (ok) Resultado.Hecho(s(R.string.hecho)) else Resultado.Error(s(R.string.no_se_pudo))
    }
}
