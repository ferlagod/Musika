package com.ferlagod.musika.data.discover

import com.ferlagod.musika.data.tags.MetadataFill
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.WeightedName
import com.ferlagod.musika.domain.stats.PlayEvent
import com.ferlagod.musika.domain.stats.SkipEvent
import kotlin.math.pow
import kotlin.random.Random

/**
 * Gustos del usuario a partir de todo lo que se sabe de él, no solo de una fuente:
 *  - «Me gusta» (los 20 más recientes, más),
 *  - escuchas, que pesan menos cuanto más antiguas (la mitad cada [HALF_LIFE_MS]),
 *  - canciones añadidas hace poco,
 *  - canciones descubiertas aquí que luego has escuchado,
 *  - y, en contra, las canciones que saltas a los pocos segundos.
 * Tener muchas canciones de un artista suma poco y con tope: ocupar espacio no es escucharlo.
 */
object TasteModel {

    const val HALF_LIFE_MS = 45L * 24 * 60 * 60 * 1000
    private const val RECENT_ADD_MS = 30L * 24 * 60 * 60 * 1000
    private const val LIKE = 4f
    private const val RECENT_LIKE = 6f
    private const val RECENT_LIKES = 20
    private const val PLAY = 3f
    private const val SKIP = 2f
    private const val DISCOVER_HIT = 3f
    private const val RECENTLY_ADDED = 0.75f
    private const val PRESENCE = 0.25f
    private const val MAX_PRESENCE = 3f

    private val unknown = setOf("<unknown>", "unknown", "desconocido", "artista desconocido", "various artists", "varios artistas", "va")

    /**
     * Un artista con su peso (0..1). [fromLikes] si lo que más aporta son tus «Me gusta» (cambia el
     * motivo que se muestra) y [bestSong], la canción suya que más te gusta, de la que parte su mix.
     */
    data class TasteArtist(val name: String, val weight: Float, val fromLikes: Boolean, val bestSong: LocalTrack?)

    data class Taste(val artists: List<TasteArtist>, val genres: List<WeightedName>)

    fun build(
        tracks: List<LocalTrack>,
        liked: List<LocalTrack>,
        plays: List<PlayEvent>,
        skips: List<SkipEvent>,
        now: Long,
        discoverHits: Set<String> = emptySet(),
        isHidden: (String) -> Boolean = { false },
    ): Taste {
        val likeW = HashMap<Long, Float>()
        liked.forEachIndexed { i, t -> likeW[t.id] = if (i < RECENT_LIKES) RECENT_LIKE else LIKE }
        val playW = HashMap<Long, Float>()
        val playedIds = HashSet<Long>()
        for (p in plays) {
            playW[p.trackId] = (playW[p.trackId] ?: 0f) + PLAY * decay(now - p.playedAtEpochMs)
            playedIds += p.trackId
        }
        val skipW = HashMap<Long, Float>()
        for (s in skips) skipW[s.trackId] = (skipW[s.trackId] ?: 0f) + SKIP * decay(now - s.skippedAtEpochMs)

        class Acc(val name: String) {
            var likes = 0f
            var other = 0f
            var presence = 0f
            var best: LocalTrack? = null
            var bestScore = 0f
        }
        val artists = LinkedHashMap<String, Acc>()
        val genreW = HashMap<String, Float>()
        val genreName = HashMap<String, String>()
        // Las Favoritas cuentan aunque la pista ya no esté en la lista de la biblioteca que llega
        val all = (tracks + liked).distinctBy { it.id }

        for (t in all) {
            val like = likeW[t.id] ?: 0f
            val hit = if (t.id in playedIds && MusicMatching.trackKey(t.title, t.artistNames.first()) in discoverHits) DISCOVER_HIT else 0f
            val added = if (now - t.dateAddedEpochSec * 1000 in 0..RECENT_ADD_MS) RECENTLY_ADDED else 0f
            val listened = (playW[t.id] ?: 0f) + hit
            val signal = like + listened + added - (skipW[t.id] ?: 0f)

            val primary = t.artistNames.first()
            val key = MusicMatching.normalize(primary)
            if (key.isNotEmpty() && key !in unknown && !isHidden(primary)) {
                val a = artists.getOrPut(key) { Acc(primary) }
                a.likes += like
                a.other += listened + added - (skipW[t.id] ?: 0f)
                a.presence = minOf(MAX_PRESENCE, a.presence + PRESENCE)
                val songScore = like + listened - (skipW[t.id] ?: 0f)
                if (songScore > a.bestScore) {
                    a.bestScore = songScore
                    a.best = t
                }
            }
            val g = maxOf(0f, signal) + PRESENCE
            t.genre?.split(';', '/', ',')?.mapNotNull { MetadataFill.cleanGenre(it) }?.forEach { genre ->
                val gk = MusicMatching.normalize(genre)
                if (gk.isNotEmpty() && gk !in unknown) {
                    genreW[gk] = (genreW[gk] ?: 0f) + g
                    genreName.putIfAbsent(gk, genre)
                }
            }
        }

        val weighted = artists.values
            .map { it to it.likes + it.other + it.presence }
            .filter { it.second > 0f }
        val maxArtist = weighted.maxOfOrNull { it.second } ?: 1f
        val tasteArtists = weighted.sortedByDescending { it.second }.map { (a, w) ->
            TasteArtist(a.name, w / maxArtist, fromLikes = a.likes > 0f && a.likes >= a.other, bestSong = a.best)
        }
        val maxGenre = genreW.values.maxOrNull() ?: 1f
        val genres = genreW.entries.sortedByDescending { it.value }.map { WeightedName(genreName.getValue(it.key), it.value / maxGenre) }
        return Taste(tasteArtists, genres)
    }

    private fun decay(ageMs: Long): Float = 0.5.pow(ageMs.coerceAtLeast(0).toDouble() / HALF_LIFE_MS).toFloat()

    /**
     * Semillas del día: las [fixed] que más pesan siempre, y el resto por sorteo entre las [pool]
     * siguientes, con más papeletas cuanto más pesan. Así cada recarga parte de artistas algo distintos
     * sin dejar de lado lo que más escuchas.
     */
    fun pickSeeds(artists: List<TasteArtist>, n: Int, fixed: Int, pool: Int, random: Random): List<TasteArtist> {
        if (artists.size <= n) return artists
        val head = artists.take(fixed)
        // Muestreo ponderado sin reemplazo (Efraimidis-Spirakis): clave u^(1/peso), se quedan las mayores
        val drawn = artists.drop(fixed).take(pool)
            .map { it to random.nextDouble().pow(1.0 / it.weight.coerceAtLeast(0.01f)) }
            .sortedByDescending { it.second }
            .take(n - head.size)
            .map { it.first }
        return head + drawn
    }
}
