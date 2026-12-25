package com.argalla.ordenes

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.argalla.ordenes.ejecutar.Almacen
import com.argalla.ordenes.ejecutar.Contacto
import com.argalla.ordenes.ejecutar.Ejecutor
import com.argalla.ordenes.ejecutar.Resultado
import com.argalla.ordenes.memoria.Clase
import com.argalla.ordenes.memoria.CofreCifrado
import com.argalla.ordenes.memoria.Habitos
import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.memoria.Recuerdo
import com.argalla.ordenes.motor.Motor
import com.argalla.ordenes.nucleo.Accion
import com.argalla.ordenes.nucleo.Catalogo
import com.argalla.ordenes.nucleo.Comprobador
import com.argalla.ordenes.nucleo.Revision
import com.argalla.ordenes.nucleo.Tiempos
import com.argalla.ordenes.pantalla.Fase
import com.argalla.ordenes.pantalla.Bienvenida
import com.argalla.ordenes.pantalla.PantallaAprendido
import com.argalla.ordenes.pantalla.PantallaVoces
import com.argalla.ordenes.pantalla.PantallaRegistro
import com.argalla.ordenes.pantalla.PantallaVoz
import com.argalla.ordenes.voz.FicheroWav
import com.argalla.ordenes.voz.FuenteAudio
import com.argalla.ordenes.voz.Microfono
import com.argalla.ordenes.voz.ExtractorSherpa
import com.argalla.ordenes.voz.Huellas
import com.argalla.ordenes.voz.Voz
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class App : Application() {
    val motor by lazy { Motor(this) }
    val almacen by lazy { Almacen(this) }
    /** Quién decide cada orden; su vocabulario sale de los datos de entrenamiento (assets/reflejo.json). */
    val reflejo by lazy { com.argalla.ordenes.nucleo.Reflejo.lee(assets.open("reflejo.json").bufferedReader().use { it.readText() }) }
    val ambito = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)
    val motorAgente by lazy { com.argalla.ordenes.motor.MotorAgente(this, ambito) }
    val escucha by lazy { com.argalla.ordenes.voz.Escucha(this, ambito).also { if (vozPropia) it.propio = reconocedorPropio } }
    /** Reconocer la voz dentro de la app en vez de con el reconocedor del teléfono (apagado: se está comparando, ver ReconocedorPropio). */
    val reconocedorPropio by lazy { com.argalla.ordenes.voz.ReconocedorPropio(java.io.File(if (fueraVale) getExternalFilesDir(null) else filesDir, "voz")) }
    var vozPropia: Boolean
        get() = getSharedPreferences("app", MODE_PRIVATE).getString("voz", "telefono") == "propia"
        set(v) { getSharedPreferences("app", MODE_PRIVATE).edit().putString("voz", if (v) "propia" else "telefono").apply(); escucha.propio = if (v) reconocedorPropio else null }
    val habla by lazy { com.argalla.ordenes.voz.Habla(this, ambito) }
    /** La memoria de cada perfil. Quién habla lo decide la sesión en cada orden. */
    val memorias by lazy { com.argalla.ordenes.memoria.Memorias(CofreCifrado(this)) }
    val huellas by lazy { Huellas(CofreCifrado(this), ExtractorSherpa(this)) }
    val registro by lazy { com.argalla.ordenes.auditoria.Registro(this) { com.argalla.ordenes.nucleo.Pruebas.registroDeFabrica(BuildConfig.BUILD_TYPE, ::llavePruebas) } }
    /** Versión de pruebas (debug o pruebas): registra en logcat y acepta el gancho de adb. Un solo criterio para toda la app. */
    val depurable = BuildConfig.DEBUG
    /** La llave de las puertas de prueba (ver `Pruebas`): solo se pone por cable. Se lee cada vez, así vale ponerla con la app abierta. */
    fun llavePruebas(): String = runCatching {
        Runtime.getRuntime().exec(arrayOf("getprop", com.argalla.ordenes.nucleo.Pruebas.PROPIEDAD)).inputStream.bufferedReader().use { it.readText() }
    }.getOrDefault("")
    /** Si valen los modelos dejados en la carpeta compartida de la app (ver `Pruebas.ficherosDeFuera`). */
    val fueraVale get() = com.argalla.ordenes.nucleo.Pruebas.ficherosDeFuera(android.os.Build.VERSION.SDK_INT, ::llavePruebas)
    /** Solo la de depuración acepta órdenes por intent, y solo con la llave: sin ella, cualquier app instalada podría mandarlas. */
    val ganchosPorIntent get() = com.argalla.ordenes.nucleo.Pruebas.porIntent(BuildConfig.BUILD_TYPE, ::llavePruebas)

    /** La pantalla de delante; null sin el permiso de accesibilidad. Es la costura por la que la lógica mira y toca otras apps. */
    val pantalla: () -> com.argalla.ordenes.nucleo.Pantalla? = { com.argalla.ordenes.pantalla.ServicioPantalla.activo }

    /** La conversación en curso: la misma para la pantalla principal y para la burbuja. */
    private val perezosa = lazy { Sesion(this) }
    val sesion by perezosa
    /** La burbuja no crea la sesión (ni carga el modelo) hasta que se le habla. */
    val haySesion get() = perezosa.isInitialized()

    override fun onCreate() {
        super.onCreate()
        registro.mudaLoViejo()
        // La burbuja mira el estado de la sesión sin que haya ninguna pantalla de Compose abierta: alguien tiene que avisar de los cambios
        val cambios = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        ambito.launch { for (c in cambios) androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        androidx.compose.runtime.snapshots.Snapshot.registerGlobalWriteObserver { cambios.trySend(Unit) }
    }

    /** Contexto con el idioma elegido para la app: el de la aplicación puede seguir en otro. */
    var textos: android.content.Context = this
}

private val Claro = lightColorScheme(
    primary = Color(0xFF0B5D4E), onPrimary = Color.White, primaryContainer = Color(0xFFD3EDE5), onPrimaryContainer = Color(0xFF06372E),
    background = Color(0xFFF6F7F4), onBackground = Color(0xFF17201D), surface = Color.White, onSurface = Color(0xFF17201D),
    surfaceVariant = Color(0xFFE7EBE6), onSurfaceVariant = Color(0xFF48544F), error = Color(0xFFA63A1E),
)
private val Oscuro = darkColorScheme(
    primary = Color(0xFF7FD6C0), onPrimary = Color(0xFF00382D), primaryContainer = Color(0xFF12463B), onPrimaryContainer = Color(0xFFD3EDE5),
    background = Color(0xFF101614), onBackground = Color(0xFFE3E9E5), surface = Color(0xFF1A2220), onSurface = Color(0xFFE3E9E5),
    surfaceVariant = Color(0xFF28322F), onSurfaceVariant = Color(0xFFB4C0BB), error = Color(0xFFFFB59F),
)

class MainActivity : ComponentActivity() {
    private val vm: Sesion get() = (application as App).sesion
    private companion object { val GANCHOS = setOf("orden", "wav", "altawav", "olvidavoz", "sin_bienvenida") }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); prueba(intent) }

    // la sesión dura lo que la app: lo que «sueles hacer a esta hora» se mira cada vez que se abre la pantalla
    override fun onStart() { super.onStart(); vm.seVe(true); vm.miraSugerencia() }
    override fun onStop() { if (!isChangingConfigurations) vm.seVe(false); super.onStop() }

    /** Solo en la versión de depuración y con la llave de pruebas puesta: adb shell am start -n …/.MainActivity --es orden "…" [--ez agente true] */
    private fun prueba(i: Intent) {
        if (i.extras?.keySet()?.any { it in GANCHOS } != true || !(application as App).ganchosPorIntent) return
        // las pruebas automáticas no pasan por la bienvenida
        if (i.extras?.keySet()?.any { it in GANCHOS } == true) getSharedPreferences("app", MODE_PRIVATE).edit().putBoolean("bienvenida", true).apply()
        i.getStringExtra("orden")?.let { vm.recibe(it, i.getBooleanExtra("agente", false)) }
        // adb push voz.wav /sdcard/Android/data/com.argalla.ordenes/files/ ; am start … --es wav voz.wav
        i.getStringExtra("wav")?.let { w -> vm.abreVoz({ FicheroWav(java.io.File(getExternalFilesDir(null), w)) }) }
        i.getStringExtra("olvidavoz")?.let { vm.olvidaVoz(it) }
        // am start … --es altawav "a.wav,b.wav,c.wav" --es nombre Ana [--ez dueno true]
        i.getStringExtra("altawav")?.let { l ->
            val fs = l.split(',').map { java.io.File(getExternalFilesDir(null), it.trim()) }
            vm.abreVoces(); vm.empiezaAltaPrueba(i.getStringExtra("nombre").orEmpty(), i.getBooleanExtra("dueno", false), fs)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        (application as App).textos = createConfigurationContext(resources.configuration)
        prueba(intent)
        setContent { MaterialTheme(if (isSystemInDarkTheme()) Oscuro else Claro) { Pantalla(vm) } }
    }
}

@Composable
private fun Pantalla(vm: Sesion) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("app", android.content.Context.MODE_PRIVATE) }
    var bienvenida by remember { mutableStateOf(!prefs.getBoolean("bienvenida", false)) }
    if (bienvenida) return Bienvenida { prefs.edit().putBoolean("bienvenida", true).apply(); bienvenida = false }
    var texto by remember { mutableStateOf("") }
    var verBurbuja by remember { mutableStateOf(false) }
    val lista = rememberLazyListState()
    val microfono = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si -> if (si) vm.abreVoz() }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val modelo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::instala) }
    val grande = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::instalaAgente) }
    fun permisoMicro() = androidx.core.content.ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
    fun escucha() {
        if (permisoMicro()) vm.abreVoz()
        else microfono.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun pide(cual: String) {
        val pkg = Uri.parse("package:" + ctx.packageName)
        when (cual) {
            "accesibilidad" -> ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            "avisos" -> ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            "ajustes" -> ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg))
            "no_molestar" -> ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            "agente" -> grande.launch(arrayOf("*/*"))
            else -> permiso.launch(cual)
        }
    }
    fun manda() { vm.recibe(texto); texto = "" }
    LaunchedEffect(vm.lineas.size, vm.pendiente) { if (vm.lineas.isNotEmpty()) lista.animateScrollToItem(vm.lineas.size) }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
                Row(Modifier.navigationBarsPadding().imePadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        texto, { if (it.endsWith('\n')) manda() else texto = it }, Modifier.weight(1f), placeholder = { Text(stringResource(R.string.escribe)) }, shape = RoundedCornerShape(26.dp), maxLines = 4,
                        enabled = vm.estado == Estado.LISTO,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { manda() }),
                    )
                    Spacer(Modifier.width(10.dp))
                    val hayTexto = texto.isNotBlank()
                    FilledIconButton({ if (hayTexto) manda() else escucha() }, Modifier.size(56.dp), enabled = vm.estado == Estado.LISTO && !vm.ocupado, shape = CircleShape) {
                        Icon(painterResource(if (hayTexto) R.drawable.ic_enviar else R.drawable.ic_micro), stringResource(if (hayTexto) R.string.enviar else R.string.hablar))
                    }
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), lista, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Cabecera(vm, { modelo.launch(arrayOf("*/*")) }, { vm.recibe(it) }, vm::abreAprendido) { verBurbuja = true } }
            vm.sugerencia?.let { a ->
                item {
                    Tarjeta(stringResource(R.string.sugerencia, vm.describe(a).trimEnd('.'))) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(vm::aceptaSugerencia, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.si_hazlo)) }
                            OutlinedButton(vm::rechazaSugerencia, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.hoy_no)) }
                        }
                    }
                }
            }
            items(vm.lineas, key = { it.id }) { Burbuja(it, ::pide) }
            item {
                when (val p = vm.pendiente) {
                    is Pendiente.Dato -> Tarjeta(p.pregunta) { TextButton(vm::descarta) { Text(stringResource(R.string.cancelar)) } }
                    is Pendiente.Confirmar -> Tarjeta(p.pregunta) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(vm::confirma, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.si_hazlo)) }
                            OutlinedButton(vm::descarta, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.no)) }
                        }
                    }
                    is Pendiente.Elegir -> Tarjeta(p.pregunta) {
                        p.opciones.forEach { c ->
                            OutlinedButton({ vm.elige(c) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("${c.nombre}  ${c.telefono}") }
                        }
                        TextButton(vm::descarta) { Text(stringResource(R.string.ninguno)) }
                    }
                    is Pendiente.Quien -> Tarjeta(p.pregunta) { TextButton(vm::descarta) { Text(stringResource(R.string.cancelar)) } }
                    null -> if (vm.ocupado) LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    else {
                        vm.rutinaPropuesta?.let { l -> TarjetaRutina(l.map(vm::describe), vm::guardaRutina, vm::rechazaRutina) }
                        if (vm.puedeCorregir) TextButton(vm::noEraEsto) { Text(stringResource(R.string.no_era_esto)) }
                    }
                }
            }
        }
    }
    if (vm.verRegistro) PantallaRegistro(vm.elRegistro, vm::cierraRegistro)
    vm.aprendido?.let { l -> PantallaAprendido(l, vm::olvida, vm::olvidaTodo, vm::cierraAprendido, vm::abreVoces, vm::paqueteDeMejora) }
    vm.voces?.let { l -> PantallaVoces(l, vm::olvidaVoz, vm::cierraVoces, { n, d -> if (permisoMicro()) vm.empiezaAlta(n, d) else microfono.launch(Manifest.permission.RECORD_AUDIO) }) }
    vm.alta?.let { a ->
        PantallaVoz(
            if (a.grabando) Fase.ESCUCHANDO else if (a.terminada) Fase.QUIETA else Fase.PENSANDO, vm.bandas,
            if (a.terminada || a.grabadas.size >= a.frases.size) a.aviso else a.frases[a.grabadas.size], if (a.terminada) "" else a.aviso,
            vm::cierraAlta, { if (!a.grabando && !a.terminada) vm.sigueAlta() },
        )
    }
    if (verBurbuja) DialogoBurbuja(prefs) { verBurbuja = false }
    if (vm.voz && !vm.enBurbuja) {
        val parcial by vm.oidoParcial.collectAsState()
        PantallaVoz(
            vm.fase, vm.bandas,
            if (vm.fase == Fase.ESCUCHANDO && !(vm.siguiendo && parcial.parcial.isEmpty())) parcial.parcial.replaceFirstChar(Char::uppercaseChar) else vm.vozTexto,
            if (vm.fase == Fase.ESCUCHANDO && parcial.parcial.isNotEmpty()) "" else vm.vozDetalle,
            vm::cierraVoz, vm::escuchaOtraVez,
        )
    }
    }
}

@Composable
private fun Cabecera(vm: Sesion, eligeModelo: () -> Unit, prueba: (String) -> Unit, aprendido: () -> Unit, burbuja: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(stringResource(R.string.titulo), fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(aprendido, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(stringResource(R.string.aprendido)) }
        Spacer(Modifier.width(12.dp))
        TextButton(burbuja, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(stringResource(R.string.burbuja)) }
        Spacer(Modifier.width(12.dp))
        TextButton(vm::abreRegistro, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(stringResource(R.string.registro)) }
    }
    when (vm.estado) {
        Estado.CARGANDO -> { Text(stringResource(R.string.cargando), color = MaterialTheme.colorScheme.onSurfaceVariant); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        Estado.SIN_MODELO, Estado.ERROR -> { Text(stringResource(R.string.sin_modelo), color = MaterialTheme.colorScheme.onSurfaceVariant); Button(eligeModelo) { Text(stringResource(R.string.elegir_modelo)) } }
        Estado.LISTO -> if (vm.lineas.isEmpty()) {
            Text(stringResource(R.string.ayuda), color = MaterialTheme.colorScheme.onSurfaceVariant)
            stringArrayResource(R.array.ejemplos).forEach { e ->
                Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { prueba(e) }, color = MaterialTheme.colorScheme.surface) { Text(e, Modifier.padding(16.dp, 14.dp)) }
            }
        }
    }
}

/** Cuándo se enseña la burbuja y cómo llamarla desde cualquier sitio. */
@Composable
private fun DialogoBurbuja(prefs: android.content.SharedPreferences, cierra: () -> Unit) {
    val ctx = LocalContext.current
    var modo by remember { mutableStateOf(prefs.getString("burbuja", null) ?: "ORDEN") }
    var seguir by remember { mutableStateOf(prefs.getBoolean("seguir", true)) }
    AlertDialog(
        onDismissRequest = cierra,
        confirmButton = { TextButton(cierra) { Text(stringResource(R.string.cerrar)) } },
        title = { Text(stringResource(R.string.bur_titulo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.bur_explica))
                listOf("ORDEN" to R.string.bur_orden, "SIEMPRE" to R.string.bur_siempre, "LLAMADA" to R.string.bur_llamada).forEach { (k, t) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(modo == k, role = Role.RadioButton) {
                            modo = k; prefs.edit().putString("burbuja", k).apply(); com.argalla.ordenes.pantalla.ServicioPantalla.activo?.miraBurbuja()
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) { RadioButton(modo == k, null); Spacer(Modifier.width(10.dp)); Text(stringResource(t)) }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(seguir, role = Role.Switch) { seguir = it; prefs.edit().putBoolean("seguir", it).apply() },
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text(stringResource(R.string.bur_seguir), Modifier.weight(1f)); Spacer(Modifier.width(10.dp)); Switch(seguir, null) }
                Text(stringResource(R.string.bur_llamar), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                if (android.os.Build.VERSION.SDK_INT >= 33) OutlinedButton({
                    (ctx.getSystemService(android.app.StatusBarManager::class.java)).requestAddTileService(
                        android.content.ComponentName(ctx, com.argalla.ordenes.pantalla.TejaBurbuja::class.java), ctx.getString(R.string.app_name),
                        android.graphics.drawable.Icon.createWithResource(ctx, R.drawable.ic_ondas), ctx.mainExecutor,
                    ) { }
                }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.bur_panel)) }
                OutlinedButton({
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }.onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) } }
                }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.bur_asistente)) }
            }
        },
    )
}

@Composable
private fun Burbuja(l: Linea, pide: (String) -> Unit) {
    val mio = l.tono == Tono.USUARIO
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mio) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp)).background(if (mio) c.primaryContainer else c.surface).padding(14.dp, 10.dp)
                .semantics { if (!mio) liveRegion = LiveRegionMode.Polite },
        ) {
            Text(l.texto, color = when (l.tono) { Tono.USUARIO -> c.onPrimaryContainer; Tono.BIEN -> c.onSurface; Tono.MAL -> c.error })
            l.permiso?.let { p -> TextButton({ pide(p) }) { Text(stringResource(if (p == "agente") R.string.elegir_modelo else R.string.dar_permiso)) } }
        }
    }
}

@Composable
private fun TarjetaRutina(cosas: List<String>, guarda: (String) -> Unit, rechaza: () -> Unit) {
    var nombre by remember { mutableStateOf("") }
    Tarjeta(stringResource(R.string.rutina_propuesta, cosas.joinToString(" · ") { it.trimEnd('.') })) {
        OutlinedTextField(nombre, { nombre = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.rutina_nombre)) }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ guarda(nombre) }, Modifier.heightIn(min = 48.dp), enabled = nombre.isNotBlank()) { Text(stringResource(R.string.guardar)) }
            OutlinedButton(rechaza, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.no)) }
        }
    }
}

@Composable
private fun Tarjeta(t: String, dentro: @Composable ColumnScope.() -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(t, fontWeight = FontWeight.Medium); dentro() }
}
