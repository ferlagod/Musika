package com.ferlagod.musika.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.musika.R
import com.ferlagod.musika.ui.common.Artwork

/**
 * Contenido del mini-reproductor flotante. El contenedor (fondo, esquinas, gesto de arrastre) lo
 * pone [PlayerSheetScaffold]; aquí solo la carátula, el título y los controles rápidos.
 */
@Composable
fun MiniPlayer(vm: PlayerViewModel, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val track by vm.currentTrack.collectAsStateWithLifecycle()
    val positionState = vm.positionUpdates().collectAsStateWithLifecycle(state.positionMs)
    val duration = state.durationMs

    // Deslizar a los lados cambia de canción; el contenido sigue al dedo y vuelve con un muelle
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val thresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    Box(
        modifier
            .fillMaxSize()
            .clickable(onClick = onOpen)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val dx = offsetX.value
                        scope.launch {
                            if (abs(dx) > thresholdPx) {
                                if (dx < 0) vm.next() else state.previousIndex?.let(vm::skipToIndex) ?: vm.previous()
                            }
                            offsetX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f) } },
                ) { change, drag ->
                    change.consume()
                    scope.launch { offsetX.snapTo((offsetX.value + drag).coerceIn(-thresholdPx * 1.6f, thresholdPx * 1.6f)) }
                }
            },
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = offsetX.value
                    alpha = 1f - (abs(offsetX.value) / (thresholdPx * 3f)).coerceIn(0f, 0.5f)
                }
                .padding(start = MiniArtStart, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Durante el despliegue la carátula la dibuja el panel (transición compartida)
            val shared = LocalSharedArtwork.current
            AnimatedContent(
                track?.contentUri, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "miniArt",
                modifier = Modifier.graphicsLayer { alpha = if (shared?.showMini != false) 1f else 0f },
            ) { uri ->
                Artwork(uri, Modifier.size(MiniArtSize), RoundedCornerShape(MiniArtCorner))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track?.title ?: state.title.orEmpty(), maxLines = 1,
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.basicMarquee(initialDelayMillis = 2_000),
                )
                Text(
                    track?.artist ?: state.artist.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = vm::togglePlayPause) {
                Icon(
                    if (state.showPause) Icons.Default.Pause else Icons.Default.PlayArrow,
                    stringResource(if (state.showPause) R.string.action_pause else R.string.action_play),
                    Modifier.size(30.dp),
                )
            }
            IconButton(onClick = vm::next) { Icon(Icons.Default.SkipNext, stringResource(R.string.action_next)) }
        }
        // Línea fina de progreso pegada al borde inferior. La posición se lee al dibujar, no al
        // componer: avanzar la barra no recompone el mini-reproductor.
        val lineColor = MaterialTheme.colorScheme.onSurface
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind {
                    val progress = if (duration > 0) (positionState.value.toFloat() / duration).coerceIn(0f, 1f) else 0f
                    val r = CornerRadius(size.height / 2)
                    drawRoundRect(lineColor.copy(alpha = 0.15f), cornerRadius = r)
                    drawRoundRect(lineColor, size = size.copy(width = size.width * progress), cornerRadius = r)
                },
        )
    }
}
