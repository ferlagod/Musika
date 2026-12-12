package com.ferlagod.musika.data.remote

import com.ferlagod.musika.domain.model.MetadataSuggestion

/** Conversión de las grabaciones de MusicBrainz en propuestas de etiquetas. */
object MusicBrainzMapping {
    /** Escapa los caracteres especiales de Lucene en un valor entre comillas. */
    fun escape(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

    fun query(title: String, artist: String?, album: String?): String = buildString {
        append("recording:\"").append(escape(title.trim())).append('"')
        artist?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" AND artist:\"").append(escape(it)).append('"') }
        album?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" AND release:\"").append(escape(it)).append('"') }
    }

    /**
     * Una propuesta por edición, de la más fiable a la menos: primero las de mayor puntuación y, en
     * cada grabación, los álbumes oficiales antes que recopilatorios, directos o ediciones raras.
     * Sin ediciones, una propuesta solo con título y artista. Como mucho [limit].
     */
    fun suggestions(recordings: List<MbRecording>, limit: Int = 20): List<MetadataSuggestion> =
        recordings.sortedByDescending { it.score }.flatMap { rec ->
            val artist = credit(rec.artistCredit) ?: ""
            val genre = rec.tags.maxByOrNull { it.count }?.name?.replaceFirstChar { it.uppercase() }
            if (rec.releases.isEmpty()) {
                listOf(
                    MetadataSuggestion(
                        recordingId = rec.id, releaseId = null, releaseGroupId = null, title = rec.title, artist = artist,
                        album = null, albumArtist = null, year = year(rec.firstReleaseDate), trackNumber = null,
                        discNumber = null, genre = genre, durationMs = rec.length, score = rec.score,
                    ),
                )
            } else {
                rec.releases.sortedBy { releaseRank(it) }.map { rel ->
                    val medium = rel.media.firstOrNull()
                    MetadataSuggestion(
                        recordingId = rec.id,
                        releaseId = rel.id,
                        releaseGroupId = rel.releaseGroup?.id?.takeIf { it.isNotBlank() },
                        title = rec.title,
                        artist = artist,
                        album = rel.title,
                        albumArtist = credit(rel.artistCredit) ?: artist.takeIf { it.isNotEmpty() },
                        year = year(rel.date) ?: year(rec.firstReleaseDate),
                        trackNumber = medium?.track?.firstOrNull()?.let { it.number?.toIntOrNull() ?: it.position },
                        discNumber = medium?.position?.takeIf { rel.media.size > 1 || it > 1 },
                        genre = genre,
                        durationMs = rec.length,
                        score = rec.score,
                    )
                }
            }
        }.distinctBy { listOf(it.title, it.artist, it.album, it.year, it.trackNumber) }.take(limit)

    /** «Artista A feat. Artista B»: nombres unidos con su frase de unión. */
    fun credit(credits: List<MbArtistCredit>): String? =
        credits.takeIf { it.isNotEmpty() }?.joinToString("") { it.name + it.joinphrase }?.trim()

    /** Año de una fecha `2011`, `2011-05` o `2011-05-23`. */
    fun year(date: String?): String? = date?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }

    private fun releaseRank(r: MbRelease): Int {
        var rank = 0
        if (!r.status.equals("Official", ignoreCase = true)) rank += 4
        if (!r.releaseGroup?.primaryType.equals("Album", ignoreCase = true)) rank += 2
        if (r.releaseGroup?.secondaryTypes.orEmpty().isNotEmpty()) rank += 1 // recopilatorio, directo...
        return rank
    }
}
