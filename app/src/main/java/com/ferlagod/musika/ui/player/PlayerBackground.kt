package com.ferlagod.musika.ui.player

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import androidx.compose.ui.platform.LocalContext
import com.ferlagod.musika.ui.artwork.ArtworkPalette
import com.ferlagod.musika.ui.artwork.TrackArtwork
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** El desenfoque real (RenderEffect) solo existe desde Android 12. */
private val BlurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Fondo inmersivo del reproductor, por capas:
 * 1. degradado base con la paleta de la carátula;
 * 2. (Android 12+) la propia carátula ampliada, muy desenfocada y algo más saturada;
 * 3. orbes de color que se desplazan despacio mientras suena y se detienen al pausar (en Android 8–11
 *    son la capa principal, porque no hay desenfoque);
 * 4. velo oscuro (o claro) que garantiza el contraste del texto.
 *
 * Todo lo animado se lee al dibujar: el fondo no recompone la pantalla.
 */
@Composable
fun ImmersiveBackground(
    artworkUri: String?,
    palette: ArtworkPalette,
    isPlaying: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(0f to palette.primary, 0.65f to palette.secondary, 1f to palette.secondary))
            },
        )
        if (BlurSupported && artworkUri != null) {
            BlurredArtwork(artworkUri, dark)
        }
        MeshOrbs(palette, isPlaying = isPlaying && animate, strength = if (BlurSupported && artworkUri != null) 0.35f else 0.75f)
        // Velo de contraste: más denso abajo, donde están los controles y la letra
        val veil = if (dark) Color.Black else Color.White
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        0f to veil.copy(alpha = if (dark) 0.30f else 0.40f),
                        0.45f to veil.copy(alpha = if (dark) 0.22f else 0.32f),
                        1f to veil.copy(alpha = if (dark) 0.62f else 0.70f),
                    ),
                )
            },
        )
    }
}

@Composable
private fun BlurredArtwork(artworkUri: String, dark: Boolean) {
    val context = LocalContext.current
    // Saturación un poco más alta (el desenfoque apaga los colores) y brillo contenido en tema oscuro
    val filter = remember(dark) {
        ColorFilter.colorMatrix(
            ColorMatrix().apply {
                setToSaturation(1.45f)
                if (dark) timesAssign(ColorMatrix().apply { setToScale(0.8f, 0.8f, 0.8f, 1f) })
            },
        )
    }
    Crossfade(artworkUri, animationSpec = tween(700), label = "blurArt") { uri ->
        AsyncImage(
            // Pequeña a propósito: el desenfoque borra el detalle y así cuesta poca memoria
            model = remember(uri) { ImageRequest.Builder(context).data(TrackArtwork(uri)).size(192).crossfade(false).build() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = filter,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.35f
                    scaleY = 1.35f
                }
                .blur(90.dp, BlurredEdgeTreatment.Rectangle),
        )
    }
}

/**
 * Orbes difusos con los tonos de la carátula. Cada uno sigue una curva de Lissajous lenta; la
 * velocidad sigue a [isPlaying] con una transición suave (respira al reproducir, se calma al pausar).
 */
@Composable
private fun MeshOrbs(palette: ArtworkPalette, isPlaying: Boolean, strength: Float) {
    val energy = animateFloatAsState(if (isPlaying) 1f else 0f, tween(1_200), label = "orbEnergy")
    val time = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(isPlaying, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            // Sigue avanzando mientras frena; parado o en segundo plano no pide fotogramas
            while (isPlaying || energy.value > 0.01f) {
                withFrameNanos { now ->
                    if (last != 0L) time.floatValue += (now - last) / 1_000_000_000f * energy.value
                    last = now
                }
            }
        }
    }
    val orbColors = listOf(
        palette.accent,
        lerp(palette.primary, Color.White, 0.25f),
        if (palette.vibrant == Color.Unspecified) palette.secondary else palette.vibrant,
        lerp(palette.accent, palette.primary, 0.5f),
    )
    Box(
        Modifier.fillMaxSize().drawBehind {
            val t = time.floatValue
            val breath = 0.9f + 0.1f * energy.value * sin(t * 0.9f)
            orbColors.forEachIndexed { i, color ->
                val speed = 0.07f + i * 0.023f
                val phase = i * PI.toFloat() / 2f
                val cx = size.width * (0.5f + 0.38f * sin(t * speed * 2f * PI.toFloat() + phase))
                val cy = size.height * (0.38f + 0.3f * cos(t * speed * 1.3f * 2f * PI.toFloat() + phase * 1.7f))
                val radius = size.maxDimension * (0.42f + 0.06f * i) * breath
                drawCircle(
                    Brush.radialGradient(
                        listOf(color.copy(alpha = strength), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset(cx, cy),
                )
            }
        },
    )
}
