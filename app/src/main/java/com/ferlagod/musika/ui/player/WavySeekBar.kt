package com.ferlagod.musika.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.ferlagod.musika.ui.common.formatDuration
import com.ferlagod.musika.ui.theme.tabular
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val WaveAmplitude = 3.2.dp
private val WaveLength = 30.dp
private val StrokeWidth = 3.5.dp
private const val WaveSpeed = 1.6f // ciclos por segundo

/**
 * Barra de progreso ondulada (estilo Android 13+): la parte reproducida ondea mientras suena y se
 * aplana al pausar o al arrastrar. Arrastrando aparece una burbuja con el tiempo exacto.
 *
 * La posición y la fase se leen solo al dibujar: el avance no recompone nada.
 *
 * @param center contenido entre los dos tiempos (la píldora de calidad).
 * Con repetición A-B, el tramo se resalta detrás de la barra con una marca en cada extremo.
 */
@Composable
fun WavySeekBar(
    position: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Tramo A-B como fracciones de la duración ([abEnd] null = solo marcado A). */
    abStart: Float? = null,
    abEnd: Float? = null,
    markerColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    center: @Composable () -> Unit = {},
) {
    val duration = durationMs.coerceAtLeast(1)
    val enabled = durationMs > 0
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val color = MaterialTheme.colorScheme.onSurface
    val amplitude = animateFloatAsState(if (isPlaying && dragFraction == null) 1f else 0f, tween(450), label = "waveAmp")
    val thumbHeight by animateDpAsState(if (dragFraction != null) 22.dp else 16.dp, label = "thumbH")
    val phase = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(isPlaying, lifecycle) {
        if (!isPlaying) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) phase.floatValue = (phase.floatValue + (now - last) / 1e9f * WaveSpeed) % 1f
                    last = now
                }
            }
        }
    }
    val path = remember { Path() }
    var widthPx by remember { mutableIntStateOf(0) }
    val fraction = { dragFraction ?: (position().toFloat() / duration).coerceIn(0f, 1f) }

    Column(modifier.fillMaxWidth().padding(top = 8.dp)) {
        // Burbuja con el tiempo al arrastrar
        Box(Modifier.fillMaxWidth().height(30.dp)) {
            var bubbleWidth by remember { mutableIntStateOf(0) }
            // Se queda compuesta y aparece con opacidad y escala (sin AnimatedVisibility para no
            // perder el último tiempo mientras se desvanece)
            val shown by animateFloatAsState(if (dragFraction != null) 1f else 0f, tween(140), label = "bubble")
            var lastFraction by remember { mutableFloatStateOf(0f) }
            dragFraction?.let { lastFraction = it }
            Text(
                formatDuration((lastFraction * duration).toLong()),
                style = MaterialTheme.typography.labelLarge.tabular,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .onSizeChanged { bubbleWidth = it.width }
                    .offset {
                        val x = lastFraction * widthPx - bubbleWidth / 2f
                        IntOffset(x.roundToInt().coerceIn(0, (widthPx - bubbleWidth).coerceAtLeast(0)), 0)
                    }
                    .graphicsLayer {
                        alpha = shown
                        scaleX = 0.8f + 0.2f * shown
                        scaleY = 0.8f + 0.2f * shown
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .background(color, MaterialTheme.shapes.small)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { widthPx = it.width }
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(position().toFloat() / duration, 0f..1f)
                    stateDescription = formatDuration(position())
                    if (enabled) setProgress { v -> onSeek((v.coerceIn(0f, 1f) * duration).toLong()); true }
                }
                .pointerInput(enabled, duration) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { o -> onSeek(((o.x / size.width).coerceIn(0f, 1f) * duration).toLong()) }
                }
                .pointerInput(enabled, duration) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFraction = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragFraction?.let { onSeek((it * duration).toLong()) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                    ) { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                },
        ) {
            val cy = size.height / 2
            val stroke = StrokeWidth.toPx()
            val x = fraction() * size.width
            val gap = 6.dp.toPx()
            // Tramo A-B: banda translúcida con marcas en los extremos
            abStart?.let { a ->
                val ax = a * size.width
                val bx = (abEnd ?: fraction()).coerceAtLeast(a) * size.width
                val band = 14.dp.toPx()
                drawRoundRect(
                    markerColor.copy(alpha = 0.22f), Offset(ax, cy - band / 2), Size((bx - ax).coerceAtLeast(2f), band),
                    CornerRadius(band / 2),
                )
                val tick = 3.dp.toPx()
                drawRoundRect(markerColor, Offset(ax - tick / 2, cy - band / 2 - 3.dp.toPx()), Size(tick, band + 6.dp.toPx()), CornerRadius(tick / 2))
                if (abEnd != null) {
                    drawRoundRect(markerColor, Offset(bx - tick / 2, cy - band / 2 - 3.dp.toPx()), Size(tick, band + 6.dp.toPx()), CornerRadius(tick / 2))
                }
            }
            // Parte pendiente: recta y tenue
            if (x + gap < size.width) {
                drawLine(color.copy(alpha = 0.25f), Offset(x + gap, cy), Offset(size.width, cy), stroke, StrokeCap.Round)
            }
            // Parte reproducida: onda cuya amplitud sigue a la reproducción
            val amp = WaveAmplitude.toPx() * amplitude.value
            val end = (x - gap).coerceAtLeast(0f)
            if (end > 0f) {
                if (amp < 0.3f) {
                    drawLine(color, Offset(0f, cy), Offset(end, cy), stroke, StrokeCap.Round)
                } else {
                    val k = 2f * PI.toFloat() / WaveLength.toPx()
                    val shift = phase.floatValue * 2f * PI.toFloat()
                    path.reset()
                    path.moveTo(0f, cy + amp * sin(-shift))
                    var px = 0f
                    val step = 2.dp.toPx()
                    while (px < end) {
                        px = (px + step).coerceAtMost(end)
                        path.lineTo(px, cy + amp * sin(px * k - shift))
                    }
                    drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            // Selector: píldora vertical
            val th = thumbHeight.toPx()
            val tw = 5.dp.toPx()
            drawRoundRect(color, Offset(x - tw / 2, cy - th / 2), Size(tw, th), CornerRadius(tw / 2))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ElapsedTime(position, dragFraction, duration, Modifier.width(56.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { center() }
            Text(
                formatDuration(durationMs), style = MaterialTheme.typography.labelSmall.tabular,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(56.dp),
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}

/** Tiempo transcurrido: su propio ámbito de recomposición (cambia una vez por segundo). */
@Composable
private fun ElapsedTime(position: () -> Long, dragFraction: Float?, duration: Long, modifier: Modifier) {
    val ms = dragFraction?.let { (it * duration).toLong() } ?: position()
    Text(
        formatDuration(ms), style = MaterialTheme.typography.labelSmall.tabular,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier,
    )
}
