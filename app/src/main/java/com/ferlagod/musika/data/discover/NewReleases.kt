package com.ferlagod.musika.data.discover

import com.ferlagod.musika.data.remote.MbReleaseGroupHit
import com.ferlagod.musika.domain.model.LocalTrack
import java.time.LocalDate

/**
 * «Novedades de tus artistas»: discos publicados hace poco por artistas que ya escuchas. Vienen de
 * Deezer o, de reserva, de MusicBrainz (varios artistas por consulta), y aquí se descarta lo que no interesa: directos,
 * recopilatorios, remezclas, discos que ya tienes y créditos que no son de verdad tus artistas.
 */
object NewReleases {

    const val ARTISTS_PER_QUERY = 10
    private val skippedTypes = setOf("live", "compilation", "remix", "dj-mix", "demo", "interview", "spokenword", "audiobook", "audio drama", "mixtape/street")

    data class Release(
        val id: String,
        val title: String,
        val artist: String,
        /** `AAAA-MM-DD` (o `AAAA-MM` si MusicBrainz no sabe el día). */
        val date: String,
        /** «Album», «EP» o «Single». */
        val kind: String,
        val score: Float,
        val artworkUrl: String?,
    )

    /** Un disco tal y como lo da el servicio, antes de decidir si interesa. */
    data class Candidate(val id: String, val title: String, val credits: List<String>, val date: String?, val kind: String?, val artworkUrl: String?)

    /** Discos de MusicBrainz sin directos, recopilatorios ni remezclas. */
    fun fromMusicBrainz(hits: List<MbReleaseGroupHit>): List<Candidate> = hits
        .filter { it.secondaryTypes.none { t -> t.lowercase() in skippedTypes } }
        .map {
            Candidate(
                it.id, it.title, it.artistCredit.map { c -> c.name }, it.firstReleaseDate, it.primaryType,
                artworkUrl = "https://coverartarchive.org/release-group/${it.id}/front-250",
            )
        }

    /** Consultas Lucene, cada una con [ARTISTS_PER_QUERY] artistas, para discos desde [from] hasta [to]. */
    fun queries(artists: List<String>, from: LocalDate, to: LocalDate): List<String> =
        artists.chunked(ARTISTS_PER_QUERY).map { batch ->
            val names = batch.joinToString(" OR ") { "artist:\"${it.replace("\\", "").replace("\"", "")}\"" }
            "($names) AND firstreleasedate:[$from TO $to] AND (primarytype:album OR primarytype:ep OR primarytype:single)"
        }

    /**
     * Se queda con los discos de [weights] (artista → peso en tus gustos) publicados entre [from] y
     * [to] que no tengas ya en [library]. Puntúa más los álbumes, los recientes y los de artistas que
     * más escuchas; como mucho [perArtist] por artista.
     */
    fun select(
        candidates: List<Candidate>,
        weights: Map<String, Float>,
        library: List<LocalTrack>,
        from: LocalDate,
        to: LocalDate,
        perArtist: Int = 2,
    ): List<Release> {
        val byKey = weights.mapKeys { MusicMatching.normalize(it.key) }
        val ownedAlbums = library.mapTo(HashSet()) { albumKey(it.groupingArtist, it.album) }
        val span = (to.toEpochDay() - from.toEpochDay()).coerceAtLeast(1).toFloat()
        return candidates.asSequence()
            .mapNotNull { hit ->
                val kind = hit.kind?.takeIf { it.lowercase() in setOf("album", "ep", "single") } ?: return@mapNotNull null
                val date = parseDate(hit.date) ?: return@mapNotNull null
                if (date < from || date > to) return@mapNotNull null
                // El crédito tiene que ser uno de tus artistas (la búsqueda por nombre es aproximada)
                val artist = hit.credits.firstOrNull { MusicMatching.normalize(it) in byKey } ?: return@mapNotNull null
                if (albumKey(artist, hit.title) in ownedAlbums) return@mapNotNull null
                val typeWeight = when (kind.lowercase()) { "album" -> 1f; "ep" -> 0.8f; else -> 0.6f }
                val recency = 0.5f + 0.5f * (date.toEpochDay() - from.toEpochDay()) / span
                Release(hit.id, hit.title.trim(), artist, hit.date!!, kind, byKey.getValue(MusicMatching.normalize(artist)) * typeWeight * recency, hit.artworkUrl)
            }
            .distinctBy { albumKey(it.artist, it.title) }
            .sortedByDescending { it.score }
            .groupBy { MusicMatching.normalize(it.artist) }
            .values.flatMap { it.take(perArtist) }
            .sortedByDescending { it.score }
    }

    private fun albumKey(artist: String, title: String) = MusicMatching.artistKey(artist) + "|" + MusicMatching.baseTitle(title)

    /** Fecha completa o, si solo hay mes, el día 1. Un año suelto no basta para saber si es reciente. */
    fun parseDate(raw: String?): LocalDate? {
        val parts = raw?.split('-')?.mapNotNull { it.toIntOrNull() } ?: return null
        return runCatching {
            when (parts.size) {
                3 -> LocalDate.of(parts[0], parts[1], parts[2])
                2 -> LocalDate.of(parts[0], parts[1], 1)
                else -> null
            }
        }.getOrNull()
    }
}
