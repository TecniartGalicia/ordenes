package com.argalla.ordenes.pantalla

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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.argalla.ordenes.R
import com.argalla.ordenes.memoria.Clase
import com.argalla.ordenes.memoria.Recuerdo

/** «Lo que he aprendido»: ver, olvidar una cosa u olvidarlo todo. */
@Composable
fun PantallaAprendido(lista: List<Recuerdo>, olvida: (Long) -> Unit, olvidaTodo: () -> Unit, cierra: () -> Unit, voces: () -> Unit) {
    BackHandler(onBack = cierra)
    var seguro by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val grupos = listOf(
        R.string.a_personas to lista.filter { it.clase == Clase.PERSONA || it.clase == Clase.SITIO },
        R.string.a_correcciones to lista.filter { it.clase == Clase.CORRECCION },
        R.string.a_preferencias to lista.filter { it.clase == Clase.PREFERENCIA },
        R.string.a_rutinas to lista.filter { it.clase == Clase.RUTINA },
        R.string.a_recorridos to lista.filter { it.clase == Clase.RECORRIDO },
    ).filter { it.second.isNotEmpty() }

    Surface(Modifier.fillMaxSize(), color = c.background) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.aprendido), Modifier.weight(1f), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.onBackground)
                    IconButton(cierra, Modifier.size(48.dp)) { Icon(painterResource(R.drawable.ic_cerrar), stringResource(R.string.cerrar), tint = c.onSurfaceVariant) }
                }
                Text(stringResource(R.string.aprendido_ayuda), color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                OutlinedButton(voces, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.voces_boton)) }
            }
            if (grupos.isEmpty()) item { Text(stringResource(R.string.aprendido_vacio), color = c.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp)) }
            grupos.forEach { (titulo, rs) ->
                item { Text(stringResource(titulo), fontWeight = FontWeight.SemiBold, color = c.primary, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)) }
                items(rs, key = { it.id }) { r ->
                    Row(
                        Modifier.fillMaxWidth().background(c.surface, RoundedCornerShape(14.dp)).padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(r.ver, Modifier.weight(1f).padding(vertical = 10.dp), color = c.onSurface)
                        TextButton({ olvida(r.id) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.olvidar)) }
                    }
                }
            }
            if (grupos.isNotEmpty()) item {
                OutlinedButton({ seguro = true }, Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.olvidar_todo), color = c.error) }
            }
        }
    }
    if (seguro) AlertDialog(
        onDismissRequest = { seguro = false },
        text = { Text(stringResource(R.string.olvidar_todo_seguro)) },
        confirmButton = { TextButton({ seguro = false; olvidaTodo() }) { Text(stringResource(R.string.olvidar_todo), color = c.error) } },
        dismissButton = { TextButton({ seguro = false }) { Text(stringResource(R.string.cancelar)) } },
    )
}
