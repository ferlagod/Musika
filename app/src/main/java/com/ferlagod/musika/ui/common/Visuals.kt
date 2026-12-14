package com.ferlagod.musika.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.sin

/**
 * `true` mientras suena algo. Lo provee la raíz de la app para que las filas de canciones animen su
 * indicador sin pasar el estado por cada pantalla.
 */
val LocalPlaybackActive = compositionLocalOf { false }

// ---------------------------------------------------------------------------------------------
// Micro-interacciones
// ---------------------------------------------------------------------------------------------

/** Rebote al pulsar: se encoge al instante y vuelve con un muelle. */
@Stable
class PopState internal constructor(private val scope: CoroutineScope) {
    internal val scale = Animatable(1f)
    fun pop() {
        scope.launch {
            scale.snapTo(0.78f)
            scale.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
        }
    }
}

@Composable
fun rememberPopState(): PopState {
    val scope = rememberCoroutineScope()
    return remember { PopState(scope) }
}

fun Modifier.popScale(state: PopState): Modifier = graphicsLayer {
    scaleX = state.scale.value
    scaleY = state.scale.value
}

// ---------------------------------------------------------------------------------------------
// Indicador de reproducción
// ---------------------------------------------------------------------------------------------

/**
 * Tres barras de ecualizador: bailan mientras suena y se quedan quietas (a distintas alturas) en
 * pausa. Se dibujan en un Canvas: la animación no recompone nada.
 */
@Composable
fun PlayingBars(playing: Boolean, color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    val time = remember { mutableFloatStateOf(0f) }
    val energy by animateFloatAsState(if (playing) 1f else 0f, tween(300), label = "barsEnergy")
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(playing, lifecycle) {
        if (!playing) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) time.floatValue += (now - last) / 1e9f
                    last = now
                }
            }
        }
    }
    Canvas(modifier) {
        val gap = size.width * 0.14f
        val barWidth = (size.width - gap * 2) / 3f
        val resting = floatArrayOf(0.45f, 0.8f, 0.6f)
        val speeds = floatArrayOf(7.1f, 9.3f, 5.7f)
        for (i in 0..2) {
            val wave = 0.5f + 0.5f * sin(time.floatValue * speeds[i] + i * 1.7f)
            val h = size.height * (resting[i] * (1f - energy) + (0.25f + 0.75f * wave) * energy)
            drawRoundRect(
                color,
                topLeft = Offset(i * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Carga con brillo (shimmer)
// ---------------------------------------------------------------------------------------------

/** Brillo diagonal que recorre el elemento, para marcadores de posición mientras carga. */
fun Modifier.shimmer(): Modifier = composed {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = -1f, targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1_300, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerProgress",
    )
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = MaterialTheme.colorScheme.surfaceContainerHighest
    drawWithContent {
        val x = size.width * progress
        drawRect(
            Brush.linearGradient(
                listOf(base, highlight, base),
                start = Offset(x - size.width * 0.6f, 0f),
                end = Offset(x, size.height),
            ),
        )
    }
}

/** Bloque gris redondeado con brillo. */
@Composable
fun ShimmerBlock(modifier: Modifier, shape: Shape = MaterialTheme.shapes.extraSmall) {
    Box(modifier.clip(shape).shimmer())
}

/** Lista de filas de canción de mentira mientras se carga la de verdad. */
@Composable
fun ShimmerTrackList(modifier: Modifier = Modifier, rows: Int = 9) {
    Column(modifier.fillMaxWidth().padding(top = 8.dp)) {
        repeat(rows) { i ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                ShimmerBlock(Modifier.size(52.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShimmerBlock(Modifier.fillMaxWidth(if (i % 3 == 0) 0.7f else 0.55f).height(14.dp))
                    ShimmerBlock(Modifier.fillMaxWidth(0.35f).height(11.dp))
                }
            }
        }
    }
}

/** Líneas de texto de mentira (letras, formularios). */
@Composable
fun ShimmerLines(modifier: Modifier = Modifier, lines: Int = 8, lineHeight: Dp = 18.dp) {
    Column(modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(lines) { i ->
            ShimmerBlock(Modifier.fillMaxWidth(listOf(0.9f, 0.7f, 0.82f, 0.6f)[i % 4]).height(lineHeight))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Portadas
// ---------------------------------------------------------------------------------------------

/**
 * Portada en mosaico 2×2 con hasta cuatro carátulas distintas (de álbumes distintos). Con menos de
 * cuatro, una sola carátula.
 */
@Composable
fun MosaicArtwork(trackUris: List<String>, modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.large) {
    if (trackUris.size < 4) {
        Artwork(trackUris.firstOrNull(), modifier, shape, iconSize = 56.dp)
        return
    }
    Column(modifier.clip(shape)) {
        trackUris.take(4).chunked(2).forEach { row ->
            Row(Modifier.weight(1f)) {
                row.forEach { uri ->
                    Artwork(uri, Modifier.weight(1f).fillMaxSize(), shape = androidx.compose.ui.graphics.RectangleShape)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Menús en hoja inferior
// ---------------------------------------------------------------------------------------------

/**
 * Menú de acciones en una hoja inferior: cabecera con lo que se va a tocar (pista, cola...) y
 * acciones grandes, cómodas con una mano.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(
    onDismiss: () -> Unit,
    header: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { header() }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

/** Cabecera estándar de [ActionSheet]: carátula, título y subtítulo. */
@Composable
fun ActionSheetHeader(artworkUri: String?, title: String, subtitle: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Artwork(artworkUri, Modifier.size(56.dp), MaterialTheme.shapes.small)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Acción de [ActionSheet]: fila alta con icono y texto. */
@Composable
fun SheetAction(
    icon: ImageVector?,
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    trailing: String? = null,
    /** Sin icono, deja su hueco para alinear con las filas que sí lo tienen. */
    indent: Boolean = false,
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(20.dp))
        } else if (indent) {
            Spacer(Modifier.width(44.dp))
        }
        Text(
            label, style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.weight(1f),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        trailing?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Fondo de la fila cuando la acción cambia de estado (para cabeceras con degradado). */
fun Modifier.verticalFade(color: Color, endColor: Color): Modifier =
    background(Brush.verticalGradient(listOf(color, endColor)))
