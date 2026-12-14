package com.ferlagod.musika.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    surfaceDim = LightSurfaceDim,
    surfaceBright = LightSurfaceBright,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    inverseSurface = LightInverseSurface,
    inverseOnSurface = LightInverseOnSurface,
    inversePrimary = LightInversePrimary,
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    onTertiary = DarkOnTertiary,
    tertiaryContainer = DarkTertiaryContainer,
    onTertiaryContainer = DarkOnTertiaryContainer,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    surfaceDim = DarkSurfaceDim,
    surfaceBright = DarkSurfaceBright,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
    inverseSurface = DarkInverseSurface,
    inverseOnSurface = DarkInverseOnSurface,
    inversePrimary = DarkInversePrimary,
)

/**
 * Escala de esquinas única para toda la app:
 * - extraSmall: miniaturas de lista y etiquetas
 * - small: mini-reproductor y portadas de cuadrícula
 * - medium: tarjetas y accesos de Inicio
 * - large: carátulas grandes (detalle y reproductor)
 * - extraLarge: buscador y paneles
 */
val MusikaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Tema de la app: paleta verde y crema del logo o, con [dynamicColor] (Android 12+), Material You.
 * Con [pureBlack] el tema oscuro usa negro puro (#000000), que en pantallas OLED apaga los píxeles.
 */
@Composable
fun MusikaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    pureBlack: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val colorScheme = if (darkTheme && pureBlack) base.toPureBlack() else base

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = MusikaShapes,
        content = content,
    )
}

/** Fondo y superficies en negro puro; los contenedores conservan un gris mínimo para separar capas. */
private fun ColorScheme.toPureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF080808),
    surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF181818),
    surfaceContainerHighest = Color(0xFF222222),
)

/**
 * Sustituye el color de acento por [seed] (el tono vivo de la carátula que suena), ajustado para que
 * tenga contraste con el fondo. Sin carátula ([seed] sin especificar) se queda el tema tal cual.
 */
@Composable
fun ArtworkAccentTheme(seed: Color, content: @Composable () -> Unit) {
    if (seed == Color.Unspecified) {
        content()
        return
    }
    val base = MaterialTheme.colorScheme
    val scheme = remember(base, seed) { base.withAccent(seed) }
    MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content)
}

internal fun ColorScheme.withAccent(seed: Color): ColorScheme {
    val dark = background.luminance() < 0.5f
    val primary = readableAccent(seed, dark)
    val onPrimary = if (primary.luminance() > 0.4f) Color(0xFF111111) else Color.White
    val onContainer = if (dark) lerp(primary, Color.White, 0.55f) else lerp(primary, Color.Black, 0.55f)
    return copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = lerp(background, primary, if (dark) 0.32f else 0.22f),
        onPrimaryContainer = onContainer,
        secondaryContainer = lerp(background, primary, if (dark) 0.22f else 0.16f),
        tertiaryContainer = lerp(background, primary, if (dark) 0.24f else 0.16f),
        onTertiaryContainer = onContainer,
        inversePrimary = readableAccent(seed, !dark),
        surfaceTint = primary,
    )
}

/** Aclara (tema oscuro) u oscurece (claro) el tono hasta que se lea bien sobre el fondo. */
internal fun readableAccent(seed: Color, dark: Boolean): Color {
    var c = seed.copy(alpha = 1f)
    repeat(8) {
        val l = c.luminance()
        c = when {
            dark && l < 0.32f -> lerp(c, Color.White, 0.18f)
            !dark && l > 0.18f -> lerp(c, Color.Black, 0.18f)
            else -> return c
        }
    }
    return c
}
