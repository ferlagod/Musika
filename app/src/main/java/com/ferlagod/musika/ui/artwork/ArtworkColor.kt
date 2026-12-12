package com.ferlagod.musika.ui.artwork

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Colores sacados de una carátula para el fondo inmersivo del reproductor. */
@Immutable
data class ArtworkPalette(
    /** Tono principal (parte superior del degradado). */
    val primary: Color,
    /** Tono secundario (parte inferior del degradado). */
    val secondary: Color,
    /** Acento vivo, para la línea activa de la letra o el progreso. */
    val accent: Color,
    /**
     * Tono más vivo de la carátula sin ajustar al tema, para el acento de toda la app.
     * [Color.Unspecified] si no hay carátula.
     */
    val vibrant: Color = Color.Unspecified,
)

/**
 * Paleta de la carátula de [trackUri] ya preparada para usarse de fondo: en tema oscuro los tonos se
 * oscurecen y en claro se aclaran, para que el texto siempre se lea. Los cambios se animan.
 */
@Composable
fun rememberArtworkPalette(trackUri: String?, background: Color, dark: Boolean): ArtworkPalette {
    val context = LocalContext.current
    val fallback = ArtworkPalette(background, background, if (dark) Color.White else Color.Black)
    val target by produceState(fallback, trackUri, dark, background) {
        value = trackUri?.let { uri ->
            withContext(Dispatchers.Default) {
                runCatching {
                    val request = ImageRequest.Builder(context)
                        .data(TrackArtwork(uri))
                        .size(128)
                        .allowHardware(false)
                        .build()
                    val bitmap = (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
                        ?: return@runCatching null
                    val p = Palette.from(bitmap).maximumColorCount(16).generate()
                    val dominant = p.dominantSwatch?.rgb ?: return@runCatching null
                    val second = (if (dark) p.darkMutedSwatch ?: p.darkVibrantSwatch else p.lightMutedSwatch ?: p.lightVibrantSwatch)?.rgb
                        ?: p.mutedSwatch?.rgb ?: dominant
                    val accent = (if (dark) p.lightVibrantSwatch ?: p.vibrantSwatch else p.darkVibrantSwatch ?: p.vibrantSwatch)?.rgb
                    val vibrant = (p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.darkVibrantSwatch ?: p.dominantSwatch)?.rgb ?: dominant
                    ArtworkPalette(
                        vibrant = Color(vibrant),
                        primary = tame(Color(dominant), background, dark, amount = 0.62f),
                        secondary = tame(Color(second), background, dark, amount = 0.45f),
                        accent = accent?.let { Color(it) } ?: fallback.accent,
                    )
                }.getOrNull()
            }
        } ?: fallback
    }
    val primary by animateColorAsState(target.primary, tween(700), label = "artPrimary")
    val secondary by animateColorAsState(target.secondary, tween(700), label = "artSecondary")
    val accent by animateColorAsState(target.accent, tween(700), label = "artAccent")
    // No se puede animar hacia «sin color»: sin carátula se devuelve sin especificar al momento
    val vibrantTarget = target.vibrant
    val vibrant by animateColorAsState(
        if (vibrantTarget == Color.Unspecified) accent else vibrantTarget, tween(700), label = "artVibrant",
    )
    return ArtworkPalette(primary, secondary, accent, if (vibrantTarget == Color.Unspecified) Color.Unspecified else vibrant)
}

/**
 * Mezcla [color] con el fondo y lo lleva a una luminosidad segura: oscuro (< 0.18) en tema oscuro y
 * claro (> 0.6) en tema claro. Así el texto blanco o negro mantiene contraste.
 */
private fun tame(color: Color, background: Color, dark: Boolean, amount: Float): Color {
    var c = lerp(background, color, amount)
    repeat(6) {
        val l = c.luminance()
        c = when {
            dark && l > 0.18f -> lerp(c, Color.Black, 0.25f)
            !dark && l < 0.6f -> lerp(c, Color.White, 0.25f)
            else -> return c
        }
    }
    return c
}

/** Color predominante de la carátula (compatibilidad con pantallas que usan un solo tono). */
@Composable
fun rememberArtworkColor(trackUri: String?, fallback: Color): Color =
    rememberArtworkPalette(trackUri, fallback, dark = fallback.luminance() < 0.5f).primary
