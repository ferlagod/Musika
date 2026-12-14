package com.ferlagod.musika.domain.model

/**
 * Listas automáticas calculadas a partir de la biblioteca y el historial de escuchas.
 */
enum class SmartPlaylistKind {
    RECENTLY_ADDED,
    MOST_PLAYED,
    NEVER_PLAYED,
    LOSSLESS,
}

object SmartPlaylists {
    private const val THIRTY_DAYS_SEC = 30L * 24 * 60 * 60
    private val LOSSLESS_EXTENSIONS = setOf("flac", "wav", "alac", "aiff", "aif", "ape", "wv", "dsf", "dff")
    private val LOSSLESS_MIMES = setOf("audio/flac", "audio/x-flac", "audio/wav", "audio/x-wav", "audio/aiff", "audio/x-aiff", "audio/alac")

    fun isLossless(track: LocalTrack): Boolean {
        val ext = track.displayName.substringAfterLast('.', "").lowercase()
        return ext in LOSSLESS_EXTENSIONS || track.mimeType.lowercase() in LOSSLESS_MIMES
    }

    fun tracksFor(
        kind: SmartPlaylistKind,
        tracks: List<LocalTrack>,
        playCounts: Map<Long, Int>,
        nowEpochSec: Long = System.currentTimeMillis() / 1_000L,
    ): List<LocalTrack> = when (kind) {
        SmartPlaylistKind.RECENTLY_ADDED -> {
            val cutoff = nowEpochSec - THIRTY_DAYS_SEC
            tracks.filter { it.dateAddedEpochSec >= cutoff }
                .sortedByDescending { it.dateAddedEpochSec }
        }
        SmartPlaylistKind.MOST_PLAYED -> {
            tracks.mapNotNull { t -> playCounts[t.id]?.takeIf { it > 0 }?.let { t to it } }
                .sortedWith(compareByDescending<Pair<LocalTrack, Int>> { it.second }.thenBy { it.first.title.lowercase() })
                .map { it.first }
        }
        SmartPlaylistKind.NEVER_PLAYED -> {
            tracks.filter { (playCounts[it.id] ?: 0) == 0 }
                .sortedBy { it.dateAddedEpochSec }
        }
        SmartPlaylistKind.LOSSLESS -> {
            tracks.filter(::isLossless)
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        }
    }
}
