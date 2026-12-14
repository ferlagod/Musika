package com.ferlagod.musika.data.discover

import com.ferlagod.musika.data.tags.MetadataFill
import com.ferlagod.musika.domain.model.LibraryProfile
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.WeightedName

/**
 * Calcula los gustos del usuario: cada pista en local cuenta 1 y cada escucha reciente cuenta 3,
 * de modo que lo que suena a menudo pesa más que lo que solo ocupa espacio.
 */
object LibraryAnalyzer {

    private const val PLAY_WEIGHT = 3f
    private val unknown = setOf("<unknown>", "unknown", "desconocido", "artista desconocido", "various artists", "varios artistas", "va")

    fun profile(tracks: List<LocalTrack>, playCounts: Map<Long, Int>, now: Long, topN: Int = 10): LibraryProfile {
        val artistWeight = HashMap<String, Float>()
        val artistName = HashMap<String, String>()
        val genreWeight = HashMap<String, Float>()
        val genreName = HashMap<String, String>()
        val owned = HashSet<String>()

        for (t in tracks) {
            val w = 1f + PLAY_WEIGHT * (playCounts[t.id] ?: 0)
            t.artistNames.forEach { owned += MusicMatching.normalize(it) }
            val primary = t.artistNames.first()
            val key = MusicMatching.normalize(primary)
            if (key.isNotEmpty() && key !in unknown) {
                artistWeight[key] = (artistWeight[key] ?: 0f) + w
                artistName.putIfAbsent(key, primary)
            }
            t.genre?.split(';', '/', ',')?.mapNotNull { MetadataFill.cleanGenre(it) }?.forEach { g ->
                val gk = MusicMatching.normalize(g)
                if (gk.isNotEmpty() && gk !in unknown) {
                    genreWeight[gk] = (genreWeight[gk] ?: 0f) + w
                    genreName.putIfAbsent(gk, g)
                }
            }
        }
        return LibraryProfile(
            topArtists = top(artistWeight, artistName, topN),
            topGenres = top(genreWeight, genreName, topN),
            ownedArtists = owned,
            totalTracks = tracks.size,
            generatedAtEpochMs = now,
        )
    }

    private fun top(weights: Map<String, Float>, names: Map<String, String>, n: Int): List<WeightedName> {
        val max = weights.values.maxOrNull() ?: return emptyList()
        return weights.entries
            .sortedByDescending { it.value }
            .take(n)
            .map { WeightedName(names.getValue(it.key), it.value / max) }
    }

    /**
     * Combina los similares de cada semilla: la puntuación de un artista es la suma de
     * peso de la semilla × parecido, y su motivo es la semilla que más aportó.
     */
    fun mergeSimilar(
        perSeed: List<Pair<WeightedName, List<Pair<String, Float>>>>,
        isOwned: (String) -> Boolean,
        limit: Int = 40,
    ): List<MergedArtist> {
        data class Acc(var name: String, var total: Float, var bestSeed: String, var bestContribution: Float)
        val acc = LinkedHashMap<String, Acc>()
        for ((seed, similar) in perSeed) {
            for ((name, match) in similar) {
                if (isOwned(name)) continue
                val key = MusicMatching.normalize(name)
                if (key.isEmpty()) continue
                val contribution = seed.weight * match.coerceIn(0f, 1f)
                val a = acc.getOrPut(key) { Acc(name, 0f, seed.name, 0f) }
                a.total += contribution
                if (contribution > a.bestContribution) {
                    a.bestContribution = contribution
                    a.bestSeed = seed.name
                }
            }
        }
        val max = acc.values.maxOfOrNull { it.total }?.takeIf { it > 0f } ?: return emptyList()
        return acc.values
            .sortedByDescending { it.total }
            .take(limit)
            .map { MergedArtist(it.name, it.bestSeed, it.total / max) }
    }

    data class MergedArtist(val name: String, val seed: String, val score: Float)
}
