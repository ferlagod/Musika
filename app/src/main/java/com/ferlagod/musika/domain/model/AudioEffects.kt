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
    val preamp: Int = 0,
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
    val preampSupported: Boolean = false,
) {
    /** Ajusta unos niveles guardados al número de bandas y al rango de este dispositivo. */
    fun fit(levels: List<Int>): List<Int> = bandFrequenciesHz.indices.map { i ->
        (levels.getOrNull(i) ?: 0).coerceIn(minLevel, maxLevel)
    }

    companion object {
        const val MIN_PREAMP_MB = -1200
        const val MAX_PREAMP_MB = 1200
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
    /** Micro-fundido de ~160 ms al pausar y reanudar para evitar cortes secos. */
    val smoothPlayPause: Boolean = true,
) {
    companion object {
        const val MAX_CROSSFADE_MS = 12_000
    }
}

/** Normalización de volumen con las etiquetas ReplayGain de cada archivo. */
enum class ReplayGainMode { OFF, TRACK, ALBUM }

/**
 * Ajustes de sonido del reproductor (además del ecualizador).
 *
 * @property speed velocidad de reproducción (1 = normal), entre [MIN_SPEED] y [MAX_SPEED].
 * @property pitch tono (1 = original); independiente de la velocidad.
 * @property skipSilence salta los silencios largos (audiolibros, grabaciones en directo...).
 * @property autoResumeOnConnect reanuda al conectar unos auriculares o un dispositivo Bluetooth.
 * @property deviceProfiles perfil de ecualización asignado a cada salida de audio
 *   (clave de [OutputDevice.key] → nombre del perfil).
 */
data class SoundSettings(
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val skipSilence: Boolean = false,
    val replayGain: ReplayGainMode = ReplayGainMode.OFF,
    val autoResumeOnConnect: Boolean = false,
    val deviceProfiles: Map<String, String> = emptyMap(),
) {
    companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 2.0f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2.0f
        /** Velocidades rápidas del selector (como en los reproductores de podcasts). */
        val SPEED_PRESETS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

        /** Ajusta al rango y a pasos de 0,05: los deslizadores no dejan valores como 1,2374. */
        fun snap(value: Float, min: Float, max: Float): Float = Math.round(value.coerceIn(min, max) * 20f) / 20f
    }
}

/** Salida de audio actual (altavoz, auriculares con cable, Bluetooth, USB). */
data class OutputDevice(
    /** Identificador estable para asignarle un perfil: `bt:Sony WH-1000XM4`, `wired`, `speaker`... */
    val key: String,
    val name: String,
    val kind: Kind,
) {
    enum class Kind { SPEAKER, WIRED, BLUETOOTH, USB, OTHER }

    /** Auriculares o altavoz externo: lo que dispara la reanudación automática. */
    val isExternal: Boolean get() = kind == Kind.WIRED || kind == Kind.BLUETOOTH || kind == Kind.USB
}
