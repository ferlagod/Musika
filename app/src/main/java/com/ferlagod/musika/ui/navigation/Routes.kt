package com.ferlagod.musika.ui.navigation

import kotlinx.serialization.Serializable

// Destinos principales (barra inferior)
@Serializable data object HomeRoute
/** [page]: sub-pestaña inicial (ver [com.ferlagod.musika.ui.library.LibraryPage]). */
@Serializable data class LibraryRoute(val page: Int = 0)
@Serializable data class FolderRoute(val volume: String? = null, val path: String = "")
@Serializable data object QueuesRoute

// Detalle
@Serializable data class AlbumRoute(val albumKey: Long)
@Serializable data class ArtistRoute(val name: String)
@Serializable data class GenreRoute(val name: String)
@Serializable data object FavoritesRoute
@Serializable data class SmartPlaylistRoute(val kind: String)
/** Lista inteligente creada por el usuario. */
@Serializable data class CustomSmartPlaylistRoute(val id: Long)
/** Editor de reglas; [id] 0 = lista nueva. */
@Serializable data class SmartPlaylistEditorRoute(val id: Long = 0)
@Serializable data class PlaylistRoute(val playlistId: Long)
@Serializable data class QueueDetailRoute(val queueId: Long)
@Serializable data object SettingsRoute
@Serializable data object SearchRoute
@Serializable data object EqualizerRoute
@Serializable data class TagEditorRoute(val trackIds: List<Long>)
@Serializable data class LyricsEditorRoute(val trackId: Long)

// Descubrir y descargas
@Serializable data object DiscoverRoute
@Serializable data class DiscoverArtistRoute(val name: String, val seed: String? = null)
/** [isMix]: radio de YouTube Music («Mix de …»); si no, una lista o un álbum que se muestra con su nombre tal cual. */
@Serializable data class DiscoverPlaylistRoute(val url: String, val title: String, val subtitle: String? = null, val artworkUrl: String? = null, val isMix: Boolean = true)
@Serializable data object DownloadsRoute
@Serializable data object DuplicatesRoute
@Serializable data object DamagedFilesRoute
@Serializable data object ExcludedFoldersRoute
@Serializable data object StatsRoute
