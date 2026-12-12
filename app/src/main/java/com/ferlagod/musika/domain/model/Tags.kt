package com.ferlagod.musika.domain.model

/** Campos editables de las etiquetas de un archivo de audio. */
enum class TagField {
    TITLE, ARTIST, ALBUM, ALBUM_ARTIST, GENRE, YEAR, TRACK, DISC, COMPOSER, COMMENT;

    /** Campos que no tiene sentido poner igual en varias pistas a la vez. */
    val perTrack: Boolean get() = this == TITLE || this == TRACK
}

/** Etiquetas leídas de un archivo. Los campos ausentes no aparecen en [values]. */
data class TrackTags(
    val trackId: Long,
    val values: Map<TagField, String>,
    val hasArtwork: Boolean,
)

sealed interface ArtworkEdit {
    data object Keep : ArtworkEdit
    data object Remove : ArtworkEdit
    class Replace(val bytes: ByteArray, val mimeType: String, val width: Int, val height: Int) : ArtworkEdit
}

/**
 * Cambios a aplicar. Solo se tocan los campos presentes en [fields]; una cadena vacía borra
 * el campo.
 */
data class TagEdit(
    val fields: Map<TagField, String> = emptyMap(),
    val artwork: ArtworkEdit = ArtworkEdit.Keep,
) {
    val isEmpty: Boolean get() = fields.isEmpty() && artwork == ArtworkEdit.Keep
}

/** Resultado de guardar un archivo `.lrc`. */
enum class LyricsSaveResult { SAVED, NEED_FOLDER_ACCESS, OUTSIDE_FOLDER, FAILED }
