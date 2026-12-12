package com.ferlagod.musika.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ferlagod.musika.data.local.mediastore.LibraryGrouping
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.Artist
import com.ferlagod.musika.domain.model.Genre
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import com.ferlagod.musika.domain.model.Playlist
import com.ferlagod.musika.ui.navigation.PlaylistRoute
import kotlinx.coroutines.launch
import com.ferlagod.musika.ui.common.TrackActions
import com.ferlagod.musika.ui.common.TrackListViewModel
import com.ferlagod.musika.ui.navigation.AlbumRoute
import com.ferlagod.musika.ui.navigation.ArtistRoute
import com.ferlagod.musika.ui.navigation.GenreRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

private val sharing = SharingStarted.WhileSubscribed(5_000)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    library: LibraryRepository,
    favorites: FavoritesRepository,
    playlistRepository: PlaylistRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists().stateIn(viewModelScope, sharing, emptyList())
    val favoriteTracks: StateFlow<List<LocalTrack>> = favorites.observeFavorites().stateIn(viewModelScope, sharing, emptyList())
    /** `null` mientras se carga la primera vez. */
    val tracks: StateFlow<List<LocalTrack>?> = library.observeTracks().stateIn(viewModelScope, sharing, null)
    val albums: StateFlow<List<Album>> = library.observeAlbums().stateIn(viewModelScope, sharing, emptyList())
    val artists: StateFlow<List<Artist>> = library.observeArtists().stateIn(viewModelScope, sharing, emptyList())
    val genres: StateFlow<List<Genre>> = library.observeGenres().stateIn(viewModelScope, sharing, emptyList())
    val currentTrackId: StateFlow<Long?> = playback.state.map { it.currentTrackId }.distinctUntilChanged()
        .stateIn(viewModelScope, sharing, null)
}

data class AlbumDetail(val album: Album, val tracks: List<LocalTrack>, val discCount: Int)

@HiltViewModel
class AlbumViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: LibraryRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    private val key = savedStateHandle.toRoute<AlbumRoute>().albumKey

    val detail: StateFlow<AlbumDetail?> = combine(library.observeAlbums(), library.observeTracks()) { albums, tracks ->
        val album = albums.firstOrNull { it.id == key } ?: return@combine null
        val albumTracks = tracks.filter { it.albumKey == key }.sortedWith(LibraryGrouping.albumTrackOrder)
        AlbumDetail(album, albumTracks, albumTracks.mapNotNull { it.discNumber }.distinct().size.coerceAtLeast(1))
    }.stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)
}

data class ArtistDetail(val name: String, val albums: List<Album>, val tracks: List<LocalTrack>)

@HiltViewModel
class ArtistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: LibraryRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    private val name = savedStateHandle.toRoute<ArtistRoute>().name

    val detail: StateFlow<ArtistDetail?> = combine(library.observeAlbums(), library.observeTracks()) { albums, tracks ->
        val own = LibraryGrouping.tracksOfArtist(tracks, name)
        val keys = own.mapTo(HashSet()) { it.albumKey }
        ArtistDetail(
            name = own.firstOrNull()?.artistNames?.firstOrNull { it.equals(name, true) } ?: name,
            albums = albums.filter { it.id in keys }.sortedByDescending { it.year ?: 0 },
            tracks = own,
        )
    }.stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)
}

@HiltViewModel
class GenreViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: LibraryRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    val name = savedStateHandle.toRoute<GenreRoute>().name

    val tracks: StateFlow<List<LocalTrack>> = library.observeTracks().map { all ->
        all.filter { t -> t.genre?.split(';', '/')?.any { it.trim().equals(name, ignoreCase = true) } == true }
    }.stateIn(viewModelScope, sharing, emptyList())

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)
}

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    favorites: FavoritesRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    /** `null` mientras se carga la primera vez. */
    val tracks: StateFlow<List<LocalTrack>?> = favorites.observeFavorites().stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)
}

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlists: PlaylistRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    private val id = savedStateHandle.toRoute<PlaylistRoute>().playlistId

    /** `null` mientras carga; se queda en `null` si la lista se borra. */
    val playlist: StateFlow<Playlist?> = playlists.observePlaylists().map { all -> all.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)

    fun remove(track: LocalTrack) = viewModelScope.launch { playlists.removeTrack(id, track.id) }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { playlists.delete(id); onDone() }
}
