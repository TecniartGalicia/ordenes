package com.argalla.ordenes.pantalla

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.argalla.ordenes.R
import com.argalla.ordenes.memoria.Memoria
import com.argalla.ordenes.voz.Voz

/**
 * Las voces que la app reconoce. La huella de voz es un dato biométrico:
 * antes de la primera alta se explica y se pide permiso expreso.
 */
@Composable
fun PantallaVoces(lista: List<Voz>, olvida: (String) -> Unit, cierra: () -> Unit, altaDe: (nombre: String, dueno: Boolean) -> Unit) {
    BackHandler(onBack = cierra)
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("voces", Context.MODE_PRIVATE) }
    var pidiendo by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var nombre by remember { mutableStateOf("") }
    var otra by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val hayDueno = lista.any { it.id == Memoria.DUENO }

    fun quiere(n: String, d: Boolean) { if (prefs.getBoolean("consentimiento", false)) altaDe(n, d) else pidiendo = n to d }

    Surface(Modifier.fillMaxSize(), color = c.background) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.voces), Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.onBackground)
                    IconButton(cierra, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.ic_cerrar), stringResource(R.string.cerrar), tint = c.onSurfaceVariant) }
                }
                Text(stringResource(R.string.voces_ayuda), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            }
            items(lista, key = { it.id }) { v ->
                Row(Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(14.dp)).padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(v.nombre, color = c.onSurface, fontWeight = FontWeight.Medium)
                        Text(stringResource(if (v.id == Memoria.DUENO) R.string.voz_dueno else R.string.voz_otra, v.frases), color = c.onSurfaceVariant, fontSize = 14.sp)
                    }
                    TextButton({ olvida(v.id) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.olvidar)) }
                }
            }
            item {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!hayDueno) Button({ quiere("", true) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.alta_mia)) }
                    if (otra) {
                        OutlinedTextField(nombre, { nombre = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.alta_nombre)) }, singleLine = true)
                        Button({ quiere(nombre.trim(), false); otra = false; nombre = "" }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = nombre.isNotBlank()) { Text(stringResource(R.string.alta_empezar)) }
                    } else OutlinedButton({ otra = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.alta_otra)) }
                }
            }
        }
    }
    pidiendo?.let { (n, d) ->
        AlertDialog(
            onDismissRequest = { pidiendo = null },
            title = { Text(stringResource(R.string.consentimiento_titulo)) },
            text = { Text(stringResource(R.string.consentimiento_texto)) },
            confirmButton = { TextButton({ prefs.edit().putBoolean("consentimiento", true).apply(); pidiendo = null; altaDe(n, d) }) { Text(stringResource(R.string.acepto)) } },
            dismissButton = { TextButton({ pidiendo = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}
