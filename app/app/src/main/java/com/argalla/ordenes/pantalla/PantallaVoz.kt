package com.argalla.ordenes.pantalla

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.argalla.ordenes.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

enum class Fase { ESCUCHANDO, PENSANDO, RESPONDIENDO, ACTUANDO, QUIETA }

private val Fondo = Color(0xFF05090A)
private val Menta = Color(0xFF4DE6C8)
private val Agua = Color(0xFF3FB8E8)
private val Violeta = Color(0xFF8E6CF0)

/**
 * La pantalla de voz: cintas de luz que siguen al espectro.
 * [bandas] se lee en cada fotograma, sin recomponer, para que vaya a 60 fps.
 */
@Composable
fun PantallaVoz(
    fase: Fase,
    bandas: () -> FloatArray,
    texto: String,
    detalle: String,
    alCerrar: () -> Unit,
    alHablar: () -> Unit,
) {
    BackHandler(onBack = alCerrar)
    val ctx = LocalContext.current
    val quieta = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var t by remember { mutableFloatStateOf(0f) }
    val nivel = remember { FloatArray(32) }
    // En reposo se anima 2 s y se para: no tiene sentido gastar batería dibujando una línea quieta
    LaunchedEffect(quieta, fase) {
        if (quieta) return@LaunchedEffect
        var antes = 0L
        var hasta = if (fase == Fase.QUIETA) 2f else Float.MAX_VALUE
        while (hasta > 0f) withFrameNanos { ahora -> if (antes != 0L) { val d = (ahora - antes) / 1e9f; t += d; hasta -= d }; antes = ahora }
    }

    Box(Modifier.fillMaxSize().background(Fondo)) {
        Canvas(Modifier.fillMaxSize()) {
            // brillo de fondo
            drawRect(Brush.radialGradient(listOf(Menta.copy(alpha = .10f), Color.Transparent), center = Offset(size.width / 2, size.height * .40f), radius = size.width * .9f))
            val b = bandas()
            val respira = when (fase) {
                Fase.PENSANDO -> .16f + .10f * sin(t * 2.2f)
                Fase.ACTUANDO -> .22f + .06f * sin(t * 3.1f)
                Fase.QUIETA -> .05f
                else -> 0f
            }
            for (k in nivel.indices) {
                val objetivo = if (fase == Fase.ESCUCHANDO || fase == Fase.RESPONDIENDO) b.getOrElse(k) { 0f } else respira
                // sin animaciones en el sistema: una forma fija; el estado lo dice el texto
                nivel[k] = if (quieta) .12f else nivel[k] + (objetivo - nivel[k]) * .35f
            }
            val cy = size.height * .40f
            val alto = size.height * .16f
            val cintas = 5
            for (c in 0 until cintas) {
                val camino = Path()
                val fase0 = c * 1.3f
                val velocidad = .6f + c * .25f
                val paso = size.width / 72f
                var x = 0f
                var px = 0f; var py = 0f
                while (x <= size.width + paso) {
                    val u = x / size.width
                    // las bandas graves en el centro, las agudas hacia los lados
                    val d = abs(u - .5f) * 2f
                    val idx = (d * (nivel.size - 1)).coerceIn(0f, nivel.size - 1f)
                    val i0 = idx.toInt(); val i1 = minOf(i0 + 1, nivel.size - 1); val f = idx - i0
                    val a = nivel[i0] * (1 - f) + nivel[i1] * f
                    val envolvente = exp(-((u - .5f) * (u - .5f)) / .09f)
                    val onda = sin(u * (5f + c) * PI.toFloat() + t * velocidad * 2f + fase0) * .7f +
                        sin(u * (11f + 2 * c) * PI.toFloat() - t * velocidad * 3f + fase0) * .3f
                    val y = cy + onda * a * alto * envolvente * (1f - c * .12f) + (c - 2) * 3f
                    // curvas por los puntos medios: suave con pocos puntos
                    if (x == 0f) camino.moveTo(x, y) else camino.quadraticTo(px, py, (px + x) / 2, (py + y) / 2)
                    px = x; py = y
                    x += paso
                }
                val color = Brush.horizontalGradient(listOf(Menta.copy(alpha = 0f), Menta, Agua, Violeta, Violeta.copy(alpha = 0f)))
                if (c < 2) drawPath(camino, color, alpha = .16f, style = Stroke(width = (8 - c * 2).dp.toPx()))
                drawPath(camino, color, alpha = .9f - c * .12f, style = Stroke(width = (2.4f - c * .3f).dp.toPx(), cap = StrokeCap.Round))
            }
        }

        Column(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp, 0.dp, 24.dp, 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(when (fase) { Fase.ESCUCHANDO -> R.string.v_escuchando; Fase.PENSANDO -> R.string.v_pensando; Fase.RESPONDIENDO -> R.string.v_respondiendo; Fase.ACTUANDO -> R.string.v_actuando; Fase.QUIETA -> R.string.v_quieta }),
                color = Menta.copy(alpha = .8f), fontSize = 14.sp, letterSpacing = 1.5.sp,
            )
            Spacer(Modifier.height(14.dp))
            AnimatedContent(texto, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "texto") { s ->
                Text(
                    s.ifEmpty { " " }, color = Color(0xFFEAF5F1), fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (detalle.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(detalle, color = Color(0xFF9FB4AD), fontSize = 17.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(alCerrar, Modifier.size(56.dp)) {
                    Icon(painterResource(R.drawable.ic_cerrar), stringResource(R.string.cerrar), tint = Color(0xFFB8C7C2))
                }
                FilledIconButton(
                    alHablar, Modifier.size(72.dp), enabled = fase == Fase.QUIETA, shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Menta, contentColor = Color(0xFF00382D), disabledContainerColor = Menta.copy(alpha = .25f), disabledContentColor = Color(0xFF00382D).copy(alpha = .6f)),
                ) { Icon(painterResource(R.drawable.ic_micro), stringResource(R.string.hablar), Modifier.size(30.dp)) }
                Spacer(Modifier.size(56.dp))
            }
        }
    }
}
