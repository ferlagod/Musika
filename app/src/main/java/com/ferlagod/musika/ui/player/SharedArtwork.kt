package com.ferlagod.musika.ui.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Carátula compartida entre el mini-reproductor y la pantalla completa. Mientras el panel se
 * despliega, [PlayerSheetScaffold] dibuja una sola carátula que interpola posición, tamaño y esquinas
 * entre las dos; cada pantalla oculta la suya hasta que el gesto termina.
 */
@Stable
class SharedArtworkState internal constructor(internal val progress: () -> Float) {
    /** Contenedor de la pantalla completa (mismo origen que el panel). */
    internal var container: LayoutCoordinates? = null

    /** Límites visibles de la carátula grande, en coordenadas del panel. Nulo si no se muestra (letra). */
    var fullBounds by mutableStateOf<Rect?>(null)
        internal set

    /** La pantalla completa debe dibujar su carátula (el panel está del todo abierto). */
    val showFull: Boolean get() = progress() >= 1f || fullBounds == null

    /** El mini-reproductor debe dibujar su carátula (el panel está recogido). */
    val showMini: Boolean get() = progress() <= 0f || fullBounds == null

    internal fun report(coords: LayoutCoordinates) {
        val c = container ?: return
        if (!c.isAttached || !coords.isAttached) return
        // Incluye las transformaciones (escala al pausar, desplazamiento del carrusel)
        fullBounds = c.localBoundingBoxOf(coords, clipBounds = false)
    }

    internal fun clear() {
        fullBounds = null
    }
}

val LocalSharedArtwork = staticCompositionLocalOf<SharedArtworkState?> { null }

/** Marca este elemento como la carátula grande que se interpola con la del mini-reproductor. */
fun Modifier.sharedFullArtwork(state: SharedArtworkState?): Modifier =
    if (state == null) this else onGloballyPositioned { state.report(it) }
