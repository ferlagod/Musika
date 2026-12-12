package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.domain.model.WeightedName

/**
 * Gustos a partir de Favoritas: de qué artistas y canciones partir, y qué canciones de las radios
 * de YouTube Music son de verdad nuevas (ni la canción ni su artista están en la biblioteca).
 */
object FavoritesTaste {

    /** Los «me gusta» más recientes cuentan el doble: reflejan mejor lo que apetece ahora. */
    private const val RECENT = 20
    private val unknown = setOf("<unknown>", "unknown", "desconocido", "artista desconocido", "various artists", "varios artistas", "va")

    /** Artistas semilla; [liked] va del «me gusta» más reciente al más antiguo. */
    fun seedArtists(liked: List<LocalTrack>, topN: Int = 6): List<WeightedName> {
        val weight = LinkedHashMap<String, Float>()
        val names = HashMap<String, String>()
        liked.forEachIndexed { i, t ->
            val name = t.artistNames.first()
            val key = MusicMatching.normalize(name)
            if (key.isEmpty() || key in unknown) return@forEachIndexed
            weight[key] = (weight[key] ?: 0f) + if (i < RECENT) 2f else 1f
            names.putIfAbsent(key, name)
        }
        val max = weight.values.maxOrNull() ?: return emptyList()
        return weight.entries.sortedByDescending { it.value }.take(topN).map { WeightedName(names.getValue(it.key), it.value / max) }
    }

    /** Canciones semilla para las radios: las más recientes, sin repetir artista para variar los mixes. */
    fun seedSongs(liked: List<LocalTrack>, n: Int = 6): List<LocalTrack> {
        val seen = HashSet<String>()
        return liked.filter { t ->
            val key = MusicMatching.normalize(t.artistNames.first())
            key.isNotEmpty() && key !in unknown && seen.add(key)
        }.take(n)
    }

    fun isNew(track: RemoteTrack, index: MusicMatching.LibraryIndex): Boolean =
        index.find(track.title, track.artist) == null &&
            credits(track.artist).none(index::ownsArtist) &&
            !titleNamesOwnedArtist(track.title, index)

    private val creditSeparators = Regex("""\s+(?:and|y|&|x|vs\.?|with|con)\s+|\s*,\s*""", RegexOption.IGNORE_CASE)

    /**
     * Todos los artistas de un crédito: «Queen and David Bowie» → el crédito entero, «Queen» y
     * «David Bowie». El entero también cuenta para no partir nombres como «Simon & Garfunkel».
     */
    fun credits(artist: String): List<String> {
        val bare = channelName(artist)
        return (listOf(artist, bare) + com.ferlagod.musika.domain.model.ArtistNames.split(bare).flatMap { it.split(creditSeparators) })
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private val bracketed = Regex("""\s*[(\[][^)\]]*[)\]]""")
    private val channelSuffix = Regex("""(?:\s*[-|]?\s*(?:vevo|official|oficial|canal oficial|music|tv))+$""", RegexOption.IGNORE_CASE)

    /** Nombre de canal sin coletillas: «Extremoduro (Oficial)», «ExtremoduroVEVO» → «Extremoduro». */
    private fun channelName(raw: String): String =
        raw.replace(bracketed, "").replace(channelSuffix, "").trim().ifEmpty { raw }

    /**
     * Vídeos subidos por terceros: YouTube da como artista el canal («Maldito») y el grupo real va en
     * el título, delante de un separador («SARATOGA "Alma Perdida"», «Barón Rojo - Concierto») o
     * detrás del último guion («Reina de la oscuridad-Saurom»). Solo se mira ahí (y al principio del título, para artistas de varias palabras): buscar el nombre en cualquier parte del título
     * descartaría canciones por artistas cuyo nombre es una palabra corriente.
     */
    private fun titleNamesOwnedArtist(title: String, index: MusicMatching.LibraryIndex): Boolean {
        val candidates = buildList {
            leadingArtist.find(title)?.let { add(it.groupValues[1]) }
            trailingArtist.find(title)?.let { add(it.groupValues[1]) }
        }
        if (candidates.any { MusicMatching.normalize(it).length >= 3 && index.ownsArtist(it) }) return true
        // Sin separador («Mägo de oz LETRA»): el título empieza por un artista tuyo de dos palabras o más.
        val words = MusicMatching.normalize(title).split(' ').filter { it.isNotEmpty() }
        return (2..minOf(4, words.size)).any { n -> words.take(n).joinToString(" ") in index.multiWordArtists }
    }

    private val leadingArtist = Regex("""^\s*([^-–—:|"“«]+?)\s*[-–—:|"“«]""")
    private val trailingArtist = Regex("""[-–—|]\s*([^-–—|]+?)\s*$""")

    /** Artistas de una radio que no tienes, en orden de aparición. */
    fun newArtists(radio: List<RemoteTrack>, index: MusicMatching.LibraryIndex): List<String> =
        radio.filter { isNew(it, index) }
            .map { com.ferlagod.musika.domain.model.ArtistNames.split(it.artist).first() }
            .distinctBy { MusicMatching.normalize(it) }

    data class NewTrack(val track: RemoteTrack, val seed: String, val score: Float)

    /**
     * Junta las canciones nuevas de todas las radios. Puntúa más las que salen en varias radios y
     * las que aparecen pronto (YouTube pone primero lo más parecido a la semilla).
     */
    fun newTracks(radios: List<Pair<String, List<RemoteTrack>>>, index: MusicMatching.LibraryIndex, limit: Int = 30): List<NewTrack> {
        class Acc(val track: RemoteTrack, var score: Float, var seed: String, var best: Float)
        val acc = LinkedHashMap<String, Acc>()
        for ((seed, radio) in radios) {
            val seenHere = HashSet<String>()
            radio.forEachIndexed { pos, t ->
                if (!isNew(t, index)) return@forEachIndexed
                val key = MusicMatching.trackKey(t.title, t.artist)
                if (!seenHere.add(key)) return@forEachIndexed
                val contribution = 1f - 0.5f * pos / radio.size.coerceAtLeast(1)
                val a = acc.getOrPut(key) { Acc(t, 0f, seed, 0f) }
                a.score += contribution
                if (contribution > a.best) { a.best = contribution; a.seed = seed }
            }
        }
        val max = acc.values.maxOfOrNull { it.score }?.takeIf { it > 0f } ?: return emptyList()
        return acc.values.sortedByDescending { it.score }.take(limit).map { NewTrack(it.track, it.seed, it.score / max) }
    }
}
