package com.ferlagod.musika.domain.model

/**
 * Canción encontrada fuera del dispositivo (recomendación, búsqueda o enlace de YouTube).
 *
 * [sourceUrl] es la página de YouTube / YouTube Music de la que se puede extraer el audio; si es
 * `null` (p. ej. viene de Last.fm), el Worker de descargas la buscará por artista y título.
 */
data class RemoteTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long? = null,
    val sourceUrl: String? = null,
    val artworkUrl: String? = null,
    /** Pista local equivalente, si ya está en la biblioteca. */
    val localTrackId: Long? = null,
) {
    val isOwned: Boolean get() = localTrackId != null

    fun toMetadata() = TrackMetadata(
        title = title,
        artist = artist,
        album = album,
        albumArtist = null,
        year = null,
        trackNumber = null,
        discNumber = null,
        genre = null,
        durationMs = durationMs,
        isrc = null,
        artworkUrl = artworkUrl,
    )
}

/** Resultado de una búsqueda o de abrir un enlace en «Descubrir». */
data class RemoteResults(
    val tracks: List<RemoteTrack>,
    /** Título de la lista si el texto era un enlace a una lista de reproducción. */
    val playlistTitle: String? = null,
)
