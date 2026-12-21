package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.WeightedName

/**
 * Junta los artistas parecidos a cada semilla en una sola lista. Los gustos de los que parten las
 * semillas se calculan en [TasteModel].
 */
object LibraryAnalyzer {

    /** Parecidos que aporta como mucho cada semilla: una sola no puede llenarlo todo. */
    const val PER_SEED = 12

    /**
     * Combina los similares de cada semilla. Cada semilla aporta sus [perSeed] más parecidos (de los
     * que no tienes) con peso de la semilla × parecido. Un artista que sale en varias semillas suma,
     * pero cada aparición extra vale la mitad que la anterior: así los artistas muy populares, que se
     * parecen a casi todo, no copan la lista. Su motivo es la semilla que más aportó.
     */
    fun mergeSimilar(
        perSeed: List<Pair<WeightedName, List<Pair<String, Float>>>>,
        isOwned: (String) -> Boolean,
        limit: Int = 40,
        perSeedLimit: Int = PER_SEED,
    ): List<MergedArtist> {
        class Acc(val name: String) {
            val contributions = ArrayList<Pair<Float, String>>()
        }
        val acc = LinkedHashMap<String, Acc>()
        for ((seed, similar) in perSeed) {
            similar.asSequence()
                .filterNot { (name, _) -> isOwned(name) || MusicMatching.normalize(name).isEmpty() }
                .sortedByDescending { it.second }
                .distinctBy { MusicMatching.normalize(it.first) }
                .take(perSeedLimit)
                .forEach { (name, match) ->
                    val contribution = seed.weight * match.coerceIn(0f, 1f)
                    acc.getOrPut(MusicMatching.normalize(name)) { Acc(name) }.contributions += contribution to seed.name
                }
        }
        val scored = acc.values.map { a ->
            val sorted = a.contributions.sortedByDescending { it.first }
            var factor = 1f
            var total = 0f
            for ((c, _) in sorted) {
                total += c * factor
                factor *= 0.5f
            }
            Triple(a.name, sorted.first().second, total)
        }
        val max = scored.maxOfOrNull { it.third }?.takeIf { it > 0f } ?: return emptyList()
        return scored
            .sortedByDescending { it.third }
            .take(limit)
            .map { (name, seed, total) -> MergedArtist(name, seed, total / max) }
    }

    /**
     * Reordena para variar: recorre la lista por puntuación y aplaza lo que ya tiene [maxPerSeed]
     * artistas de la misma semilla. Lo aplazado va al final, en su orden.
     */
    fun diversify(artists: List<MergedArtist>, maxPerSeed: Int): List<MergedArtist> {
        val count = HashMap<String, Int>()
        val first = ArrayList<MergedArtist>()
        val later = ArrayList<MergedArtist>()
        for (a in artists) {
            val n = count[a.seed] ?: 0
            if (n < maxPerSeed) {
                first += a
                count[a.seed] = n + 1
            } else {
                later += a
            }
        }
        return first + later
    }

    data class MergedArtist(val name: String, val seed: String, val score: Float)
}
