package com.ferlagod.musika.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val ThumbHeight = 52.dp

/**
 * Barra de desplazamiento rápido para listas largas: aparece al desplazarse, se arrastra para
 * saltar a cualquier punto y muestra una burbuja con la letra (o texto) de [label].
 *
 * Solo recibe toques mientras es visible, para no tapar los botones de menú de las filas.
 * Con menos de [minItems] elementos no se muestra.
 */
@Composable
fun FastScroller(
    state: LazyListState,
    label: (index: Int) -> String?,
    modifier: Modifier = Modifier,
    minItems: Int = 50,
) {
    val total by remember(state) { derivedStateOf { state.layoutInfo.totalItemsCount } }
    if (total < minItems) return
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val visible = dragging || state.isScrollInProgress
    val alpha by animateFloatAsState(
        if (visible) 1f else 0f,
        tween(durationMillis = if (visible) 120 else 500, delayMillis = if (visible) 0 else 900),
        label = "scrollerAlpha",
    )
    val fraction by remember(state) {
        derivedStateOf {
            val last = (state.layoutInfo.totalItemsCount - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)
            (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f)
        }
    }

    BoxWithConstraints(modifier.fillMaxHeight().width(64.dp)) {
        val trackPx = constraints.maxHeight.toFloat()
        val thumbPx = with(LocalDensity.current) { ThumbHeight.toPx() }
        val shown = if (dragging) dragFraction else fraction
        val thumbY = (shown * (trackPx - thumbPx)).roundToInt()

        fun jumpTo(f: Float) {
            dragFraction = f.coerceIn(0f, 1f)
            val target = (dragFraction * (total - 1)).roundToInt()
            scope.launch { state.scrollToItem(target) }
        }

        // Burbuja con la letra mientras se arrastra
        if (dragging) {
            label((dragFraction * (total - 1)).roundToInt())?.let { text ->
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(0, (thumbY - thumbPx / 4).roundToInt()) }
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(50, 50, 8, 50)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1,
                    )
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, thumbY) }
                .padding(end = 2.dp)
                .size(width = 20.dp, height = ThumbHeight)
                .graphicsLayer { this.alpha = alpha }
                .then(
                    if (alpha > 0f) {
                        Modifier.pointerInput(total, trackPx) {
                            detectVerticalDragGestures(
                                onDragStart = { dragging = true; dragFraction = fraction },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, dy ->
                                change.consume()
                                jumpTo(dragFraction + dy / (trackPx - thumbPx))
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .width(if (dragging) 8.dp else 5.dp)
                    .fillMaxHeight()
                    .background(
                        if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        CircleShape,
                    ),
            )
        }
    }
}

/** Primera letra para la burbuja: «#» si empieza por número o símbolo. */
fun fastScrollLetter(text: String): String {
    val c = text.trim().firstOrNull { it.isLetterOrDigit() } ?: return "#"
    return if (c.isLetter()) c.uppercaseChar().toString() else "#"
}
