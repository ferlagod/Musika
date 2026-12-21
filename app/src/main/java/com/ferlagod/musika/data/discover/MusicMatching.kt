package com.ferlagod.musika.data.discover

import com.ferlagod.musika.domain.model.ArtistNames
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.model.RemoteTrack
import java.text.Normalizer
import kotlin.math.abs

/** Comparación tolerante de títulos y artistas entre la biblioteca y fuentes externas. */
object MusicMatching {

    private val marks = Regex("""\p{M}+""")
    private val bracketed = Regex("""[(\[][^)\]]*[)\]]""")
    private val featuring = Regex("""\s(feat\.?|ft\.?|featuring|con)\s.*$""")
    private val versionSuffix = Regex("""\s-\s.*(remaster|version|versión|live|en directo|mono|stereo|edit|mix).*$""")
    private val nonAlnum = Regex("""[^\p{L}\p{N}]+""")

    /** Minúsculas, sin acentos ni signos y con espacios simples. */
    fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(marks, "")
            .replace("&", " and ")
            .replace(nonAlnum, " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    private val looseNoise = setOf("and", "y", "e", "the", "band", "official", "oficial", "vevo", "music", "tv", "topic")

    /**
     * Clave flexible de artista: sin conectores ni coletillas de canal y sin espacios.
     * «Fito & Fitipaldis» y «Fito y Fitipaldis» → `fitofitipaldis`; «Survivor Band» → `survivor`.
     */
    fun looseArtistKey(name: String): String =
        normalize(name).split(' ').filter { it.isNotEmpty() && it !in looseNoise }.joinToString("")

    /**
     * Índice del canal de YouTube Music que es de verdad el artista [wanted]: mismo nombre, o el mismo
     * salvo acentos, conectores y coletillas de canal («SaratogaVEVO», «Fito y Fitipaldis - Topic»).
     * Si ninguno coincide, `null`: es mejor no poner foto que poner la de otro artista que se llama
     * parecido (buscar «Rhapsody» devuelve primero a «Rapsody»).
     */
    fun matchingArtistChannel(wanted: String, channels: List<String>): Int? {
        val exact = normalize(wanted)
        if (exact.isEmpty()) return null
        channels.indexOfFirst { normalize(it) == exact }.takeIf { it >= 0 }?.let { return it }
        val loose = looseArtistKey(wanted).ifEmpty { return null }
        return channels.indexOfFirst { looseArtistKey(it).removeSuffix("vevo") == loose }.takeIf { it >= 0 }
    }

    /** Título sin «(Remastered 2011)», «- Live», «feat. X»...: la canción «base». */
    fun baseTitle(title: String): String {
        val lower = title.lowercase()
            .replace(bracketed, " ")
            .replace(versionSuffix, " ")
            .replace(featuring, " ")
        return normalize(lower)
    }

    fun artistKey(artist: String): String = normalize(ArtistNames.split(artist).first())

    fun trackKey(title: String, artist: String): String = "${artistKey(artist)}|${baseTitle(title)}"

    /** Índice de la biblioteca para saber si una canción externa ya está en local. */
    class LibraryIndex(tracks: List<LocalTrack>) {
        private val byKey = HashMap<String, Long>(tracks.size * 2)
        val artists: Set<String>

        /** Mismos artistas con [looseArtistKey], para reconocer «Fito & Fitipaldis» como «Fito y Fitipaldis». */
        private val looseArtists: Set<String>
        /** Artistas de dos palabras o más, para buscarlos al principio de títulos de vídeos de canales. */
        val multiWordArtists: Set<String>

        init {
            val names = HashSet<String>()
            for (t in tracks) {
                val title = baseTitle(t.title)
                for (name in t.artistNames) {
                    val a = normalize(name)
                    names += a
                    byKey.putIfAbsent("$a|$title", t.id)
                }
                names += normalize(t.artist)
                t.albumArtist?.takeIf { it.isNotBlank() }?.let { names += normalize(it) }
            }
            artists = names
            looseArtists = names.mapNotNullTo(HashSet()) { looseArtistKey(it).takeIf { k -> k.length >= 3 } }
            multiWordArtists = names.filterTo(HashSet()) { ' ' in it }
        }

        fun find(title: String, artist: String): Long? {
            val t = baseTitle(title)
            return ArtistNames.split(artist).firstNotNullOfOrNull { byKey["${normalize(it)}|$t"] }
        }

        fun ownsArtist(name: String): Boolean {
            val n = normalize(name)
            if (n in artists) return true
            val loose = looseArtistKey(n)
            return loose.length >= 3 && loose in looseArtists
        }

        fun mark(track: RemoteTrack): RemoteTrack = track.copy(localTrackId = find(track.title, track.artist))
    }

    private val unwanted = listOf("live", "en directo", "cover", "karaoke", "instrumental", "remix", "8d", "slowed", "sped up", "nightcore", "reaction", "tutorial", "lyrics video")

    /**
     * Puntuación 0..1 de lo bien que [candidate] (resultado de YouTube) corresponde a la canción
     * buscada. Combina parecido de título, artista y duración, y penaliza versiones no pedidas.
     */
    fun sourceScore(candidate: RemoteTrack, title: String, artist: String, durationMs: Long?): Double {
        val wantedTitle = baseTitle(title)
        val gotTitle = baseTitle(candidate.title)
        var score = 0.55 * tokenSimilarity(wantedTitle, gotTitle)

        val wantedArtist = artistKey(artist)
        val gotArtist = normalize(candidate.artist)
        val fullTitle = normalize(candidate.title)
        score += when {
            gotArtist == wantedArtist -> 0.3
            wantedArtist.isNotEmpty() && (wantedArtist in gotArtist || gotArtist in wantedArtist) -> 0.25
            wantedArtist.isNotEmpty() && wantedArtist in fullTitle -> 0.2
            else -> 0.0
        }

        val got = candidate.durationMs
        score += if (durationMs != null && got != null) {
            val diff = abs(durationMs - got)
            when {
                diff <= 5_000 -> 0.15
                diff <= 15_000 -> 0.08
                diff > 60_000 -> -0.25
                else -> 0.0
            }
        } else {
            0.05
        }

        val wantedLower = normalize(title)
        if (unwanted.any { word -> containsWord(fullTitle, word) && !containsWord(wantedLower, word) }) score -= 0.3
        return score.coerceIn(0.0, 1.0)
    }

    /** El mejor candidato si su puntuación llega a [minScore]. */
    fun bestSource(candidates: List<RemoteTrack>, title: String, artist: String, durationMs: Long?, minScore: Double = 0.55): RemoteTrack? =
        candidates
            .filter { it.sourceUrl != null }
            .map { it to sourceScore(it, title, artist, durationMs) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= minScore }
            ?.first

    private fun containsWord(text: String, word: String): Boolean =
        Regex("""(^|\s)${Regex.escape(word)}($|\s)""").containsMatchIn(text)

    /** Parecido de Jaccard entre las palabras de dos textos ya normalizados. */
    fun tokenSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val ta = a.split(' ').filter { it.isNotEmpty() }.toSet()
        val tb = b.split(' ').filter { it.isNotEmpty() }.toSet()
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        return ta.intersect(tb).size.toDouble() / ta.union(tb).size
    }
}
