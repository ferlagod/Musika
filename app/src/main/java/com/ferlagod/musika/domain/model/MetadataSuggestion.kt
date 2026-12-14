package com.ferlagod.musika.domain.model

/**
 * Propuesta de etiquetas encontrada en MusicBrainz para una canción: una por edición (disco) en la
 * que aparece la grabación. La carátula se descarga aparte, de Cover Art Archive.
 */
data class MetadataSuggestion(
    val recordingId: String,
    val releaseId: String?,
    val releaseGroupId: String?,
    val title: String,
    val artist: String,
    val album: String?,
    val albumArtist: String?,
    val year: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val genre: String?,
    val durationMs: Long?,
    /** Puntuación de MusicBrainz o iTunes (0-100). */
    val score: Int,
    /** URL directa de portada (p. ej. iTunes 600×600); complemento o respaldo a Cover Art Archive. */
    val coverUrl: String? = null,
) {
    val hasCoverSource: Boolean get() = releaseId != null || releaseGroupId != null || coverUrl != null

    /** Campos que rellenaría, para la confirmación. */
    val fields: Map<TagField, String>
        get() = buildMap {
            put(TagField.TITLE, title)
            put(TagField.ARTIST, artist)
            album?.let { put(TagField.ALBUM, it) }
            albumArtist?.let { put(TagField.ALBUM_ARTIST, it) }
            year?.let { put(TagField.YEAR, it) }
            trackNumber?.let { put(TagField.TRACK, it.toString()) }
            discNumber?.let { put(TagField.DISC, it.toString()) }
            genre?.let { put(TagField.GENRE, it) }
        }.filterValues { it.isNotBlank() }
}
