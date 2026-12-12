package com.ferlagod.musika.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.size
import com.ferlagod.musika.ui.common.Artwork
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SheetSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
private val MiniHeight = 64.dp
private val MiniGap = 6.dp
// Carátula del mini-reproductor (ver MiniPlayer) y de la pantalla completa
internal val MiniArtStart = 8.dp
internal val MiniArtSize = 46.dp
internal val MiniArtCorner = 10.dp
internal val FullArtCorner = 20.dp
/** Velocidad (px/s) a partir de la cual un gesto rápido abre o cierra aunque no llegue a la mitad. */
private const val FlingVelocity = 900f

/** Estado del reproductor desplegable: 0 = mini-reproductor, 1 = pantalla completa. */
@Stable
class PlayerSheetState internal constructor(initialExpanded: Boolean, private val scope: CoroutineScope) {
    internal val progress = Animatable(if (initialExpanded) 1f else 0f)

    val fraction: Float get() = progress.value.coerceIn(0f, 1f)
    val isExpanded: Boolean get() = progress.targetValue >= 1f

    fun expand() {
        scope.launch { progress.animateTo(1f, SheetSpring) }
    }

    fun collapse() {
        scope.launch { progress.animateTo(0f, SheetSpring) }
    }

    internal fun snapCollapsed() {
        scope.launch { progress.snapTo(0f) }
    }

    /** Sigue al dedo: [deltaPx] positivo es hacia abajo; [rangePx] es el recorrido total del panel. */
    internal fun dragBy(deltaPx: Float, rangePx: Float) {
        if (rangePx <= 0f) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo((progress.value - deltaPx / rangePx).coerceIn(0f, 1f))
        }
    }

    internal fun settle(velocityPx: Float) {
        val target = when {
            velocityPx < -FlingVelocity -> 1f
            velocityPx > FlingVelocity -> 0f
            else -> if (progress.value > 0.5f) 1f else 0f
        }
        scope.launch { progress.animateTo(target, SheetSpring) }
    }
}

@Composable
fun rememberPlayerSheetState(): PlayerSheetState {
    val scope = rememberCoroutineScope()
    var savedExpanded by rememberSaveable { mutableStateOf(false) }
    val state = remember { PlayerSheetState(savedExpanded, scope) }
    LaunchedEffect(state) { snapshotFlow { state.isExpanded }.collect { savedExpanded = it } }
    return state
}

/**
 * Estructura principal al estilo YouTube Music: contenido, barra de pestañas y un mini-reproductor
 * flotante que se despliega a pantalla completa arrastrándolo hacia arriba (o tocándolo) y se
 * recoge arrastrando hacia abajo o con «atrás». Mientras se despliega, la barra de pestañas baja.
 *
 * @param showPlayer hay algo en la cola.
 * @param showChrome `false` en pantallas a pantalla completa (editores): oculta barra y reproductor.
 */
@Composable
fun PlayerSheetScaffold(
    state: PlayerSheetState,
    showPlayer: Boolean,
    showChrome: Boolean,
    miniContainerColor: Color,
    artworkUri: String?,
    bottomBar: @Composable () -> Unit,
    snackbarHost: @Composable () -> Unit,
    mini: @Composable (onExpand: () -> Unit) -> Unit,
    full: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    LaunchedEffect(showPlayer) { if (!showPlayer) state.snapCollapsed() }
    val shared = remember(state) { SharedArtworkState { state.fraction } }

    // Hace de Scaffold: pinta el fondo y fija el color de contenido para todas las pantallas
    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val fullHeight = maxHeight
        val fullHeightPx = constraints.maxHeight.toFloat()
        var barHeightPx by remember { mutableIntStateOf(0) }
        val playerVisible = showPlayer && showChrome
        // El muelle puede pasarse un poco de 0..1: sin limitar, márgenes y esquinas saldrían negativos
        val p = if (playerVisible) state.fraction.coerceIn(0f, 1f) else 0f
        val barPx = if (showChrome) barHeightPx else 0
        val barHeight = with(density) { barPx.toDp() }
        val contentBottom = barHeight + if (playerVisible) MiniHeight + MiniGap * 2 else 0.dp

        content(PaddingValues(bottom = contentBottom))

        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = contentBottom)) { snackbarHost() }

        if (playerVisible) {
            val miniPx = with(density) { MiniHeight.toPx() }
            val collapsedBottomPx = barPx + with(density) { MiniGap.toPx() }
            val rangePx = fullHeightPx - miniPx - collapsedBottomPx
            val corner = lerp(16.dp, 0.dp, p)
            val shape = RoundedCornerShape(corner)
            val dragState = rememberDraggableState { delta -> state.dragBy(delta, rangePx) }

            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, -(collapsedBottomPx * (1f - p)).roundToInt()) }
                    .padding(horizontal = lerp(8.dp, 0.dp, p))
                    .fillMaxWidth()
                    .height(lerp(MiniHeight, fullHeight, p))
                    .shadow(lerp(10.dp, 0.dp, p), shape, clip = true)
                    .background(miniContainerColor)
                    // Borde interior fino y translúcido: separa el mini-reproductor de lo que hay debajo
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f * (1f - p)), shape)
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity -> state.settle(velocity) },
                    ),
            ) {
                if (p > 0f) {
                    // Se mide siempre a pantalla completa: al desplegar solo cambia el recorte, no el diseño.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(Alignment.Top, unbounded = true)
                            .height(fullHeight)
                            .onGloballyPositioned { shared.container = it }
                            .graphicsLayer { alpha = ((p - 0.08f) / 0.5f).coerceIn(0f, 1f) },
                    ) { CompositionLocalProvider(LocalSharedArtwork provides shared) { full() } }
                }
                if (p < 0.35f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(MiniHeight)
                            .graphicsLayer { alpha = (1f - p / 0.25f).coerceIn(0f, 1f) },
                    ) {
                        CompositionLocalProvider(
                            LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                            LocalSharedArtwork provides shared,
                        ) {
                            mini(state::expand)
                        }
                    }
                }
                // Transición morfológica: una sola carátula crece desde el mini-reproductor hasta su
                // sitio en la pantalla completa (tamaño, posición y esquinas siguen al gesto)
                val target = shared.fullBounds
                if (p > 0f && p < 1f && target != null && !target.isEmpty) {
                    val mini = with(density) {
                        Rect(Offset(MiniArtStart.toPx(), ((MiniHeight - MiniArtSize) / 2).toPx()), Size(MiniArtSize.toPx(), MiniArtSize.toPx()))
                    }
                    val r = androidx.compose.ui.geometry.lerp(mini, target, p)
                    val artShape = RoundedCornerShape(lerp(MiniArtCorner, FullArtCorner, p))
                    Artwork(
                        artworkUri,
                        Modifier
                            .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                            .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                            .shadow(lerp(0.dp, 20.dp, p), artShape),
                        artShape,
                        iconSize = lerp(24.dp, 96.dp, p),
                    )
                }
            }
            BackHandler(enabled = state.isExpanded) { state.collapse() }
        }

        if (showChrome) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, (p * barHeightPx).roundToInt()) }
                    .onSizeChanged { barHeightPx = it.height },
            ) { bottomBar() }
        }
    }
    }
}
