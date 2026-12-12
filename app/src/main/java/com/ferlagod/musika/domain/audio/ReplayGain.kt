package com.ferlagod.musika.domain.audio

import com.ferlagod.musika.domain.model.ReplayGainMode
import kotlin.math.pow

/**
 * Valores ReplayGain de una pista, en dB (ganancia) y en escala lineal (pico, 1.0 = 0 dBFS).
 * Cualquier campo puede faltar: muchas pistas solo tienen la ganancia de pista.
 */
data class ReplayGainInfo(
    val trackGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumGainDb: Float? = null,
    val albumPeak: Float? = null,
) {
    val isEmpty: Boolean get() = trackGainDb == null && albumGainDb == null
}

/**
 * Lectura de etiquetas ReplayGain y cálculo del volumen a aplicar.
 *
 * La normalización es «segura»: nunca sube el volumen por encima del original (factor ≤ 1), así
 * que no puede saturar ni recortar. Con el pico conocido, además, se limita la ganancia para que
 * el pico no pase de 0 dBFS.
 */
object ReplayGain {
    private val number = Regex("""[-+]?\d+(?:[.,]\d+)?""")

    /** Ajuste para alinear EBU R128 (-23 LUFS, etiquetas de Opus) con ReplayGain (-18 LUFS). */
    private const val R128_TO_RG_DB = 5f

    /**
     * Extrae los valores de un mapa de etiquetas (nombre → texto). Los nombres no distinguen
     * mayúsculas: `REPLAYGAIN_TRACK_GAIN` (Vorbis, APE), `replaygain_track_gain` (TXXX de ID3 o
     * `----:com.apple.iTunes:` de MP4) y `R128_TRACK_GAIN` (Opus, entero Q7.8 respecto a -23 LUFS).
     */
    fun fromTags(tags: Map<String, String>): ReplayGainInfo {
        val byName = tags.entries.associate { (k, v) -> normalizeKey(k) to v }
        fun gain(key: String) = byName[key]?.let(::parseGain)
        fun peak(key: String) = byName[key]?.let(::parsePeak)
        fun r128(key: String) = byName[key]?.trim()?.toIntOrNull()?.let { it / 256f + R128_TO_RG_DB }
        return ReplayGainInfo(
            trackGainDb = gain("replaygain_track_gain") ?: r128("r128_track_gain"),
            trackPeak = peak("replaygain_track_peak"),
            albumGainDb = gain("replaygain_album_gain") ?: r128("r128_album_gain"),
            albumPeak = peak("replaygain_album_peak"),
        )
    }

    /** `"-6.54 dB"`, `"+1,2 dB"`, `"-3"` → dB; null si no es un número razonable (±64 dB). */
    fun parseGain(raw: String): Float? =
        number.find(raw)?.value?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() && it in -64f..64f }

    /** Pico lineal positivo (`"0.988525"`); valores absurdos se descartan. */
    fun parsePeak(raw: String): Float? =
        number.find(raw)?.value?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f && it < 100f }

    /**
     * Ganancia en dB para el [mode] pedido. Si falta la del álbum se usa la de pista y al revés:
     * una pista suelta sin etiqueta de álbum también se normaliza. null = no hay datos.
     */
    fun gainDb(info: ReplayGainInfo, mode: ReplayGainMode, preampDb: Float = 0f): Float? {
        val (gain, peak) = when (mode) {
            ReplayGainMode.OFF -> return null
            ReplayGainMode.TRACK -> (info.trackGainDb to info.trackPeak).takeIf { it.first != null }
                ?: (info.albumGainDb to info.albumPeak)
            ReplayGainMode.ALBUM -> (info.albumGainDb to info.albumPeak).takeIf { it.first != null }
                ?: (info.trackGainDb to info.trackPeak)
        }
        var db = (gain ?: return null) + preampDb
        // Protección de picos: el pico amplificado no puede superar 0 dBFS
        if (peak != null && peak > 0f) db = minOf(db, -20f * kotlin.math.log10(peak))
        return db
    }

    /** Factor de volumen lineal entre 0 y 1 (1 = sin cambios). */
    fun volumeFactor(info: ReplayGainInfo?, mode: ReplayGainMode, preampDb: Float = 0f): Float {
        val db = info?.let { gainDb(it, mode, preampDb) } ?: return 1f
        return dbToLinear(db).coerceIn(MIN_FACTOR, 1f)
    }

    fun dbToLinear(db: Float): Float = 10f.pow(db / 20f)

    private fun normalizeKey(key: String): String =
        key.trim().lowercase().substringAfterLast(':') // `----:com.apple.iTunes:replaygain_track_gain`

    /** Ni la pista más ruidosa baja de -40 dB: evita silencios por etiquetas corruptas. */
    private const val MIN_FACTOR = 0.01f
}
