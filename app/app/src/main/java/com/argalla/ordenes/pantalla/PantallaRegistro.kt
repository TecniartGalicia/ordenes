package com.argalla.ordenes.pantalla

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.argalla.ordenes.R
import com.argalla.ordenes.auditoria.Registro

/** El registro de hoy para auditar: qué se pidió, qué entendió, qué hizo y qué vio el agente. */
@Composable
fun PantallaRegistro(registro: Registro, cierra: () -> Unit) {
    BackHandler(onBack = cierra)
    val ctx = LocalContext.current
    var activo by remember { mutableStateOf(registro.activo) }
    var texto by remember { mutableStateOf(registro.lee()) }
    val desliza = rememberScrollState()
    LaunchedEffect(texto) { desliza.scrollTo(desliza.maxValue) }
    val c = MaterialTheme.colorScheme

    Surface(Modifier.fillMaxSize(), color = c.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.registro), Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.onBackground)
                IconButton(cierra, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.ic_cerrar), stringResource(R.string.cerrar), tint = c.onSurfaceVariant) }
            }
            Text(stringResource(R.string.registro_ayuda, registro.carpeta?.path.orEmpty()), color = c.onSurfaceVariant, fontSize = 14.sp)
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.registro_activo), Modifier.weight(1f), color = c.onBackground)
                Switch(activo, { activo = it; registro.activo = it })
            }
            Surface(Modifier.weight(1f).fillMaxWidth(), color = c.surface, shape = MaterialTheme.shapes.medium) {
                SelectionContainer {
                    Text(
                        texto.ifEmpty { stringResource(R.string.registro_vacio) },
                        Modifier.verticalScroll(desliza).horizontalScroll(rememberScrollState()).padding(10.dp),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp, color = c.onSurface, softWrap = false,
                    )
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ texto = registro.lee() }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.registro_recargar)) }
                OutlinedButton({
                    val t = registro.lee(5000).takeLast(90_000)
                    runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.registro_compartir)) }
                OutlinedButton({ registro.borra(); texto = "" }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.registro_borrar), color = c.error) }
            }
        }
    }
}
