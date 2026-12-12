package com.ferlagod.musika.domain.model

/**
 * Ajustes del ecualizador que se aplican al reproductor.
 *
 * @property bandLevels nivel de cada banda en milibelios (100 mB = 1 dB), en el orden de
 *   [EqCapabilities.bandFrequenciesHz]. Vacío = plano.
 * @property bassBoost intensidad del refuerzo de graves, de 0 a 1000.
 * @property profileName perfil elegido por última vez (solo para mostrarlo); null = personalizado.
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val bandLevels: List<Int> = emptyList(),
    val bassBoost: Int = 0,
    val profileName: String? = null,
)

/** Perfil de ecualización: los del sistema ([builtIn]) o los que guarda el usuario. */
data class EqProfile(
    val id: Long,
    val name: String,
    val bandLevels: List<Int>,
    val bassBoost: Int,
    val builtIn: Boolean = false,
)

/** Lo que admite el ecualizador del dispositivo. Varía según el fabricante. */
data class EqCapabilities(
    val bandFrequenciesHz: List<Int>,
    val minLevel: Int,
    val maxLevel: Int,
    val presets: List<EqProfile>,
    val bassBoostSupported: Boolean,
) {
    /** Ajusta unos niveles guardados al número de bandas y al rango de este dispositivo. */
    fun fit(levels: List<Int>): List<Int> = bandFrequenciesHz.indices.map { i ->
        (levels.getOrNull(i) ?: 0).coerceIn(minLevel, maxLevel)
    }
}

/**
 * Transiciones entre pistas. El gapless lo hace siempre ExoPlayer; el fundido encadenado
 * ([crossfadeMs] > 0) solapa el final de una pista con el principio de la siguiente.
 *
 * @property gaplessAlbums no aplicar el fundido entre pistas consecutivas del mismo álbum
 *   (discos en directo, óperas o álbumes conceptuales que deben sonar sin cortes).
 */
data class TransitionSettings(
    val crossfadeMs: Int = 0,
    val gaplessAlbums: Boolean = true,
) {
    companion object {
        const val MAX_CROSSFADE_MS = 12_000
    }
}
