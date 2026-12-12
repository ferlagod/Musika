package com.ferlagod.musika.ui.player

import com.ferlagod.musika.domain.playback.AudioFormatInfo
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Texto de la píldora de calidad: `FLAC · 24 bit · 96 kHz` o `MP3 · 320 kbps`.
 *
 * Prefiere lo que lee el reproductor ([format]); si aún no lo sabe, deduce el códec del tipo MIME
 * del archivo y la tasa de bits de tamaño ÷ duración (redondeada a la tasa estándar más cercana,
 * porque la carátula y las etiquetas inflan un poco el tamaño).
 */
object AudioQuality {
    private val lossless = setOf("FLAC", "ALAC", "WAV", "AIFF", "APE", "WavPack")
    private val standardKbps = listOf(64, 96, 128, 160, 192, 224, 256, 320)

    fun label(fileMimeType: String?, format: AudioFormatInfo?, sizeBytes: Long, durationMs: Long): String? {
        val codec = codecName(format?.mimeType) ?: codecName(fileMimeType) ?: return null
        val parts = mutableListOf(codec)
        if (codec in lossless) {
            format?.bitDepth?.let { parts += "$it bit" }
            format?.sampleRateHz?.let { parts += khz(it) }
        } else {
            val kbps = format?.bitrate?.let { it / 1000 }?.takeIf { it > 0 }
                ?: estimateKbps(sizeBytes, durationMs)
            kbps?.let { parts += "$it kbps" }
        }
        return parts.joinToString(" · ")
    }

    fun isLossless(label: String?): Boolean = label != null && lossless.any { label.startsWith(it) }

    internal fun codecName(mime: String?): String? = when (mime?.lowercase()) {
        null, "" -> null
        "audio/flac", "audio/x-flac" -> "FLAC"
        "audio/alac" -> "ALAC"
        "audio/mpeg", "audio/mp3", "audio/mpeg-l2", "audio/mpeg-l1" -> "MP3"
        "audio/mp4a-latm", "audio/aac", "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac-adts" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/vorbis", "audio/ogg", "application/ogg" -> "Vorbis"
        "audio/wav", "audio/x-wav", "audio/wave", "audio/raw" -> "WAV"
        "audio/aiff", "audio/x-aiff" -> "AIFF"
        "audio/ape", "audio/x-ape" -> "APE"
        "audio/x-wavpack", "audio/wavpack" -> "WavPack"
        "audio/x-ms-wma" -> "WMA"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        else -> mime.substringAfter('/').removePrefix("x-").uppercase().takeIf { it.isNotBlank() }
    }

    internal fun estimateKbps(sizeBytes: Long, durationMs: Long): Int? {
        if (sizeBytes <= 0 || durationMs < 1_000) return null
        val raw = (sizeBytes * 8.0 / durationMs).roundToInt() // bits por ms = kbps
        val nearest = standardKbps.minBy { abs(it - raw) }
        // Hasta un 6 % por encima (etiquetas, carátula) o un 2 % por debajo se considera la estándar
        return if (raw in (nearest * 0.98).toInt()..(nearest * 1.06).toInt()) nearest else raw
    }

    private fun khz(hz: Int): String {
        val k = hz / 1000.0
        return if (k % 1.0 == 0.0) "${k.toInt()} kHz" else "${"%.1f".format(java.util.Locale.ROOT, k)} kHz"
    }
}
