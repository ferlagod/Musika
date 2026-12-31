package com.ferlagod.musika.domain.model

/**
 * Elemento sugerido en la pestaña «Descubrir». Siempre lleva el motivo ([reason]) por el que
 * se recomienda, calculado a partir de la biblioteca local.
 */
sealed interface DiscoveredItem {
    /** Clave estable: `<fuente>:<tipo>:<id externo o artista|título normalizados>`. */
    val key: String
    val source: DiscoverySource
    val reason: RecommendationReason
    val artworkUrl: String?
    /** Relevancia 0..1 para ordenar dentro de cada sección. */
    val score: Float

    data class Artist(
        override val key: String,
        override val source: DiscoverySource,
        override val reason: RecommendationReason,
        override val artworkUrl: String?,
        override val score: Float,
        val name: String,
        val musicBrainzId: String?,
        val tags: List<String>,
    ) : DiscoveredItem

    data class Album(
        override val key: String,
        override val source: DiscoverySource,
        override val reason: RecommendationReason,
        override val artworkUrl: String?,
        override val score: Float,
        val title: String,
        val artist: String,
        val year: Int?,
        val trackCount: Int?,
        val musicBrainzId: String?,
        /** Fecha de publicación `AAAA-MM[-DD]` (novedades). */
        val releaseDate: String? = null,
        /** «Album», «EP» o «Single». */
        val kind: String? = null,
    ) : DiscoveredItem

    data class Track(
        override val key: String,
        override val source: DiscoverySource,
        override val reason: RecommendationReason,
        override val artworkUrl: String?,
        override val score: Float,
        val title: String,
        val artist: String,
        val album: String?,
        val durationMs: Long?,
        val isrc: String?,
        /** Si ya existe en la biblioteca local, el ID de la [LocalTrack] equivalente. */
        val localTrackId: Long?,
        /** Página de YouTube de la que se descarga. */
        val url: String? = null,
    ) : DiscoveredItem {
        val isOwned: Boolean get() = localTrackId != null
    }

    data class Playlist(
        override val key: String,
        override val source: DiscoverySource,
        override val reason: RecommendationReason,
        override val artworkUrl: String?,
        override val score: Float,
        val title: String,
        val owner: String?,
        val url: String,
        val trackCount: Int?,
    ) : DiscoveredItem
}

enum class DiscoverySource { LASTFM, MUSICBRAINZ, DEEZER, SPOTIFY, YOUTUBE_MUSIC, LOCAL }

/** Por qué se recomienda algo; [seed] es el artista, género o playlist de origen. */
sealed interface RecommendationReason {
    val seed: String

    data class SimilarToArtist(override val seed: String) : RecommendationReason
    /** Parecido a un artista o canción de Favoritas. */
    data class SimilarToLiked(override val seed: String) : RecommendationReason
    data class MissingAlbumOf(override val seed: String) : RecommendationReason
    data class TopTrackOf(override val seed: String) : RecommendationReason
    data class PopularInGenre(override val seed: String) : RecommendationReason
    data class FromImportedPlaylist(override val seed: String) : RecommendationReason
    /** Disco reciente de un artista que escuchas. */
    data class NewRelease(override val seed: String) : RecommendationReason
}

/** Contenido explorado bajo demanda para un género musical concreto en «Descubrir». */
data class GenreDiscovery(
    val genre: String,
    val playlists: List<DiscoveredItem.Playlist>,
    val tracks: List<RemoteTrack>,
    /** Artistas destacados del género que no tienes. */
    val artists: List<String> = emptyList(),
)

/**
 * Algo que el usuario ha pedido no volver a ver en «Descubrir»: un artista entero ([isArtist]) o
 * un elemento concreto (canción, mix, lista...). [target] es lo que se compara al filtrar.
 */
data class HiddenRecommendation(val target: String, val label: String, val isArtist: Boolean)
