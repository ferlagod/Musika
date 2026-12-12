package com.ferlagod.musika.data.library

import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.domain.model.LocalTrack
import kotlin.math.abs

/** Copias de una misma canción; [bestId] es la que se sugiere conservar. */
data class DuplicateGroup(val tracks: List<LocalTrack>, val bestId: Long) {
    val key: Long get() = tracks.minOf { it.id }
}

/**
 * Busca canciones repetidas: mismo artista principal, mismo título «base» (sin «(Remastered)»,
 * «feat. X»...) y duración parecida. La duración evita juntar, p. ej., una versión en directo
 * mucho más larga con la de estudio.
 */
object DuplicateFinder {

    /** Diferencia máxima de duración entre copias de la misma canción. */
    const val DURATION_TOLERANCE_MS = 3_000L

    private val unknownArtists = setOf("", "unknown", "unknown artist", "desconocido", "artista desconocido")
    private val lossless = setOf("audio/flac", "audio/x-flac", "audio/wav", "audio/x-wav", "audio/alac", "audio/x-alac")

    fun find(tracks: List<LocalTrack>): List<DuplicateGroup> =
        tracks.asSequence()
            .filter { it.durationMs > 0 }
            .mapNotNull { t ->
                val artist = MusicMatching.artistKey(t.artist)
                val title = MusicMatching.baseTitle(t.title)
                if (artist in unknownArtists || title.isEmpty()) null else "$artist|$title" to t
            }
            .groupBy({ it.first }, { it.second })
            .values
            .filter { it.size > 1 }
            .flatMap(::byDuration)
            .map { copies ->
                val best = best(copies)
                // La sugerida primero; el resto, de más a menos calidad.
                DuplicateGroup(listOf(best) + (copies - best).sortedByDescending(::quality), best.id)
            }
            .sortedWith(compareBy({ MusicMatching.normalize(it.tracks.first().artist) }, { MusicMatching.normalize(it.tracks.first().title) }))
            .toList()

    /** Parte un grupo en tandas cuyas duraciones consecutivas difieren como mucho la tolerancia. */
    private fun byDuration(tracks: List<LocalTrack>): List<List<LocalTrack>> {
        val sorted = tracks.sortedBy { it.durationMs }
        val clusters = mutableListOf(mutableListOf(sorted.first()))
        for (t in sorted.drop(1)) {
            val current = clusters.last()
            if (abs(t.durationMs - current.last().durationMs) <= DURATION_TOLERANCE_MS) current += t
            else clusters += mutableListOf(t)
        }
        return clusters.filter { it.size > 1 }
    }

    /** Tasa de bits aproximada en kbps, a partir del tamaño y la duración. */
    fun bitrateKbps(t: LocalTrack): Int =
        if (t.durationMs <= 0) 0 else (t.sizeBytes * 8 / t.durationMs).toInt()

    fun isLossless(t: LocalTrack): Boolean =
        t.mimeType.lowercase() in lossless || t.displayName.substringAfterLast('.').lowercase() in setOf("flac", "wav", "alac")

    /** Sin pérdida antes que con pérdida; luego más kbps. */
    private fun quality(t: LocalTrack): Long = (if (isLossless(t)) 1_000_000L else 0L) + bitrateKbps(t)

    /** La de más calidad; a igualdad, la que tiene más etiquetas y luego la más antigua. */
    private fun best(copies: List<LocalTrack>): LocalTrack = copies.maxWith(
        compareBy<LocalTrack> { quality(it) / 16 } // diferencias de pocos kbps no cuentan
            .thenBy { listOf(it.year, it.trackNumber, it.genre, it.albumArtist).count { v -> v != null } }
            .thenByDescending { it.dateAddedEpochSec },
    )
}
