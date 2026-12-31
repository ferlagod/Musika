package com.ferlagod.musika.ui.library

import com.ferlagod.musika.domain.model.CustomSmartPlaylist
import com.ferlagod.musika.domain.repository.SmartPlaylistRepository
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
import com.ferlagod.musika.R
import com.ferlagod.musika.domain.model.AlbumSort
import com.ferlagod.musika.domain.model.ArtistSort
import com.ferlagod.musika.domain.model.LibrarySortSettings
import com.ferlagod.musika.domain.model.SmartPlaylistKind
import com.ferlagod.musika.domain.model.SmartPlaylists
import com.ferlagod.musika.domain.model.TrackSort
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.domain.usecase.LibrarySorting
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.navigation.SmartPlaylistRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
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

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    library: LibraryRepository,
    favorites: FavoritesRepository,
    history: PlayHistoryRepository,
    private val playlistRepository: PlaylistRepository,
    smartPlaylists: SmartPlaylistRepository,
    private val settings: SettingsRepository,
    private val messages: UiMessages,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    val sort: StateFlow<LibrarySortSettings> = settings.settings.map { it.sort }.distinctUntilChanged()
        .stateIn(viewModelScope, sharing, LibrarySortSettings())

    val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists().stateIn(viewModelScope, sharing, emptyList())
    val favoriteTracks: StateFlow<List<LocalTrack>> = favorites.observeFavorites().stateIn(viewModelScope, sharing, emptyList())
    private val playCounts = history.observeRecentTrackIds(1).mapLatest { history.playCountsSince(0) }
    val smartCounts: StateFlow<Map<SmartPlaylistKind, Int>> = combine(library.observeTracks(), playCounts) { list, counts ->
        SmartPlaylistKind.entries.associateWith { kind -> SmartPlaylists.tracksFor(kind, list, counts).size }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyMap())
    /** Listas inteligentes del usuario y cuántas canciones tiene cada una ahora mismo. */
    val customSmart: StateFlow<List<Pair<CustomSmartPlaylist, Int>>> = smartPlaylists.observeAll().let { all ->
        combine(all, smartPlaylists.observeTracks(all.map { l -> l.map { it.rules } })) { lists, tracks ->
            lists.mapIndexed { i, p -> p to (tracks.getOrNull(i)?.size ?: 0) }
        }.stateIn(viewModelScope, sharing, emptyList())
    }
    /** `null` mientras se carga la primera vez. Ya en el orden elegido. */
    val tracks: StateFlow<List<LocalTrack>?> = combine(library.observeTracks(), sort.map { it.tracks }.distinctUntilChanged()) { t, s ->
        LibrarySorting.tracks(t, s)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, null)
    val albums: StateFlow<List<Album>> = combine(library.observeAlbums(), sort.map { it.albums }.distinctUntilChanged()) { a, s ->
        LibrarySorting.albums(a, s)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())
    val artists: StateFlow<List<Artist>> = combine(library.observeArtists(), sort.map { it.artists }.distinctUntilChanged()) { a, s ->
        LibrarySorting.artists(a, s)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, emptyList())
    val genres: StateFlow<List<Genre>> = library.observeGenres().stateIn(viewModelScope, sharing, emptyList())
    val currentTrackId: StateFlow<Long?> = playback.state.map { it.currentTrackId }.distinctUntilChanged()
        .stateIn(viewModelScope, sharing, null)

    fun setTrackSort(s: TrackSort) = viewModelScope.launch { settings.updateSort { it.copy(tracks = s) } }
    fun setAlbumSort(s: AlbumSort) = viewModelScope.launch { settings.updateSort { it.copy(albums = s) } }
    fun setArtistSort(s: ArtistSort) = viewModelScope.launch { settings.updateSort { it.copy(artists = s) } }

    /** Pistas de los álbumes elegidos, cada álbum en su orden natural. */
    fun tracksOfAlbums(keys: Set<Long>): List<LocalTrack> {
        val order = albums.value.map { it.id }.filter { it in keys }
        val byAlbum = tracks.value.orEmpty().filter { it.albumKey in keys }.groupBy { it.albumKey }
        return order.flatMap { byAlbum[it].orEmpty().sortedWith(LibraryGrouping.albumTrackOrder) }
    }

    fun createPlaylist(name: String, onCreated: (Long) -> Unit) = viewModelScope.launch {
        val id = playlistRepository.create(name)
        val created = playlistRepository.observePlaylists().first().firstOrNull { it.id == id }?.name ?: name
        messages.post(R.string.msg_playlist_created, created)
        onCreated(id)
    }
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
    private val favorites: FavoritesRepository,
    private val messages: UiMessages,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    fun unlike(tracks: List<LocalTrack>) = viewModelScope.launch {
        favorites.setLiked(tracks.map { it.id }, liked = false)
        messages.post(R.string.msg_removed_from_favorites, tracks.size)
    }

    /** `null` mientras se carga la primera vez. */
    val tracks: StateFlow<List<LocalTrack>?> = favorites.observeFavorites().stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)
}

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playlists: PlaylistRepository,
    private val messages: UiMessages,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    private val id = savedStateHandle.toRoute<PlaylistRoute>().playlistId

    /** `null` mientras carga; se queda en `null` si la lista se borra. */
    val playlist: StateFlow<Playlist?> = playlists.observePlaylists().map { all -> all.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)

    fun remove(track: LocalTrack) = viewModelScope.launch { playlists.removeTrack(id, track.id) }
    fun removeAll(tracks: List<LocalTrack>) = viewModelScope.launch {
        playlists.removeTracks(id, tracks.map { it.id })
        messages.post(R.string.msg_removed_from_playlist, tracks.size)
    }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { playlists.delete(id); onDone() }

    fun rename(name: String) = viewModelScope.launch {
        if (!playlists.rename(id, name)) messages.post(R.string.msg_playlist_name_taken)
    }

    /** Guarda el orden tras arrastrar (IDs visibles en su nuevo orden). */
    fun reorder(visibleOrder: List<Long>) = viewModelScope.launch { playlists.reorder(id, visibleOrder) }

    fun exportTo(uri: String) = viewModelScope.launch {
        playlists.exportM3u(id, uri)
            .onSuccess { messages.post(R.string.msg_playlist_exported, it) }
            .onFailure { messages.post(R.string.msg_playlist_export_failed) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SmartPlaylistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    library: LibraryRepository,
    history: PlayHistoryRepository,
    playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {
    val kind: SmartPlaylistKind = runCatching {
        SmartPlaylistKind.valueOf(savedStateHandle.toRoute<SmartPlaylistRoute>().kind)
    }.getOrDefault(SmartPlaylistKind.RECENTLY_ADDED)

    private val playCounts = history.observeRecentTrackIds(1).mapLatest { history.playCountsSince(0) }

    val tracks: StateFlow<List<LocalTrack>?> = combine(library.observeTracks(), playCounts) { list, counts ->
        SmartPlaylists.tracksFor(kind, list, counts)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, null)

    val currentTrackId = playback.state.map { it.currentTrackId }.distinctUntilChanged().stateIn(viewModelScope, sharing, null)
}
