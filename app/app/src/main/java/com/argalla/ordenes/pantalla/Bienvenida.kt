package com.argalla.ordenes.pantalla

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import com.argalla.ordenes.R
import com.argalla.ordenes.pantalla.ServicioPantalla

/** Un paso de la bienvenida: qué es, por qué hace falta y si ya está dado. */
private data class PasoBienvenida(val titulo: Int, val texto: Int, val boton: Int?, val dado: (Context) -> Boolean, val pide: () -> Unit)

/**
 * La primera vez: qué hace la app, que no tiene internet, y los permisos uno a uno, cada uno con su porqué.
 * Todo se puede saltar; lo que falte se pedirá cuando haga falta.
 */
@Composable
fun Bienvenida(termina: () -> Unit) {
    val ctx = LocalContext.current
    var i by remember { mutableIntStateOf(0) }
    var refresco by remember { mutableIntStateOf(0) }
    val permisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresco++ }
    // al volver de los ajustes del sistema, se vuelve a mirar qué está dado
    val ciclo = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(ciclo) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresco++ }
        ciclo.addObserver(o); onDispose { ciclo.removeObserver(o) }
    }
    fun tiene(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun abre(i: Intent) = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    val pasos = remember {
        listOf(
            PasoBienvenida(R.string.b_hola_t, R.string.b_hola, null, { true }, {}),
            PasoBienvenida(R.string.b_micro_t, R.string.b_micro, R.string.dar_permiso, { tiene(Manifest.permission.RECORD_AUDIO) }) { permisos.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
            PasoBienvenida(R.string.b_contactos_t, R.string.b_contactos, R.string.dar_permiso, { tiene(Manifest.permission.READ_CONTACTS) && tiene(Manifest.permission.CALL_PHONE) }) {
                permisos.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE))
            },
            PasoBienvenida(R.string.b_pantalla_t, R.string.b_pantalla, R.string.b_abrir_accesibilidad, { ServicioPantalla.activo != null }) { abre(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            PasoBienvenida(R.string.b_avisos_t, R.string.b_avisos, R.string.dar_permiso, { c ->
                Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty().contains(ComponentName(c, ServicioAvisos::class.java).flattenToString())
            }) { abre(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            PasoBienvenida(R.string.b_listo_t, R.string.b_listo, null, { true }, {}),
        )
    }
    val p = pasos[i]
    val dado = remember(i, refresco) { p.dado(ctx) }
    val c = MaterialTheme.colorScheme

    Surface(Modifier.fillMaxSize(), color = c.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
            Text(stringResource(R.string.b_paso, i + 1, pasos.size), color = c.primary, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(p.titulo), fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, color = c.onBackground)
            Spacer(Modifier.height(16.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(stringResource(p.texto), fontSize = 17.sp, lineHeight = 25.sp, color = c.onSurfaceVariant)
                if (p.titulo == R.string.b_pantalla_t) {
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton({ abre(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.b_abrir_app))
                    }
                }
            }
            if (p.boton != null) {
                if (dado) Text(stringResource(R.string.b_hecho), color = c.primary, fontWeight = FontWeight.Medium, modifier = Modifier.padding(vertical = 12.dp))
                else Button(p.pide, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(p.boton)) }
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (i > 0) OutlinedButton({ i-- }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.b_atras)) }
                Button({ if (i == pasos.lastIndex) termina() else i++ }, Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text(stringResource(if (i == pasos.lastIndex) R.string.b_empezar else if (p.boton != null && !dado) R.string.b_ahora_no else R.string.b_siguiente))
                }
            }
        }
    }
}
