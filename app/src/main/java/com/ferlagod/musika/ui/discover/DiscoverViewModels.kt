package com.ferlagod.musika.ui.discover

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.ferlagod.musika.R
import com.ferlagod.musika.data.discover.MusicMatching
import com.ferlagod.musika.data.remote.LastFmException
import com.ferlagod.musika.domain.model.DiscoveredItem
import com.ferlagod.musika.domain.model.GenreDiscovery
import com.ferlagod.musika.domain.model.HiddenRecommendation
import com.ferlagod.musika.domain.model.RecommendationReason
import com.ferlagod.musika.domain.model.DiscoverySource
import com.ferlagod.musika.domain.model.DownloadStatus
import com.ferlagod.musika.domain.model.RemoteResults
import com.ferlagod.musika.domain.model.RemoteTrack
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.DiscoverRepository
import com.ferlagod.musika.domain.repository.DownloadRepository
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.SettingsRepository
import com.ferlagod.musika.ui.common.UiMessages
import com.ferlagod.musika.ui.navigation.DiscoverArtistRoute
import com.ferlagod.musika.ui.navigation.DiscoverPlaylistRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

/**
 * «No me interesa» con opción de deshacer, y aviso al motor de recomendaciones de lo que te llamó
 * la atención. Se ejecuta en el ámbito de la app: el «Deshacer» puede pulsarse tras salir de la pantalla.
 */
class DiscoverFeedback @Inject constructor(
    private val discover: DiscoverRepository,
    private val messages: UiMessages,
    @com.ferlagod.musika.core.di.ApplicationScope private val scope: kotlinx.coroutines.CoroutineScope,
) {
    val hidden: Flow<List<HiddenRecommendation>> = discover.observeHidden()

    fun hideArtist(name: String) {
        scope.launch {
            discover.hideArtist(name)
            val target = MusicMatching.normalize(name)
            messages.postWithAction(R.string.discover_hidden_artist, R.string.action_undo, {
                scope.launch { discover.unhide(HiddenRecommendation(target, name, isArtist = true)) }
            }, name)
        }
    }

    fun hideItem(item: DiscoveredItem) {
        scope.launch {
            discover.hideItem(item)
            messages.postWithAction(R.string.discover_hidden_item, R.string.action_undo, {
                scope.launch { discover.unhide(HiddenRecommendation(item.key, "", isArtist = false)) }
            })
        }
    }

    fun unhide(hidden: HiddenRecommendation) {
        scope.launch { discover.unhide(hidden) }
    }

    fun clearHidden() {
        scope.launch { discover.clearHidden() }
    }

    fun engaged(key: String) {
        scope.launch { discover.markEngaged(key) }
    }

    fun engaged(track: RemoteTrack) = engaged(discover.trackKey(track))

    fun downloaded(tracks: List<RemoteTrack>) {
        scope.launch { discover.recordDownloaded(tracks) }
    }
}

/** Descargas desde «Descubrir»: aviso de uso personal, estado por canción y reproducción local. */
class DiscoverDownloads @Inject constructor(
    private val downloads: DownloadRepository,
    private val settings: SettingsRepository,
    private val playback: PlaybackController,
    private val messages: UiMessages,
    val preview: com.ferlagod.musika.data.discover.TrackPreview,
    val feedback: DiscoverFeedback,
) {
    /** Último estado de descarga por canción (`artista|título` normalizados). */
    val statusByKey: Flow<Map<String, DownloadStatus>> = downloads.observeDownloads().map { list ->
        list.sortedBy { it.createdAtEpochMs }
            .associate { MusicMatching.trackKey(it.metadata.title, it.metadata.artist) to it.status }
    }

    val activeCount: Flow<Int> = downloads.observeDownloads().map { list -> list.count { it.isActive } }

    suspend fun noticeAccepted(): Boolean = settings.settings.first().downloadNoticeAccepted

    suspend fun acceptNotice() = settings.setDownloadNoticeAccepted()

    suspend fun enqueue(tracks: List<RemoteTrack>, originUrl: String?) {
        tracks.forEach(feedback::engaged)
        feedback.downloaded(tracks)
        val origin = if (tracks.all { it.sourceUrl != null }) DiscoverySource.YOUTUBE_MUSIC else DiscoverySource.LASTFM
        val ids = downloads.enqueue(tracks, origin, originUrl)
        if (ids.isNotEmpty()) messages.post(R.string.msg_download_queued, ids.size)
    }

    /** Pone la canción local a continuación y salta a ella, sin vaciar la cola actual. */
    fun playLocal(trackId: Long) {
        playback.enqueue(listOf(trackId), next = true)
        playback.skipToNext()
        playback.play()
    }
}

fun RemoteTrack.key(): String = MusicMatching.trackKey(title, artist)

/** Base de las pantallas con canciones descargables. */
abstract class DownloadingViewModel(private val dl: DiscoverDownloads) : ViewModel() {

    val statuses: StateFlow<Map<String, DownloadStatus>> =
        dl.statusByKey.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    data class PendingDownload(val tracks: List<RemoteTrack>, val originUrl: String?)

    private val _pendingNotice = MutableStateFlow<PendingDownload?>(null)
    /** Descarga a la espera de que el usuario acepte el aviso de uso personal. */
    val pendingNotice: StateFlow<PendingDownload?> = _pendingNotice.asStateFlow()

    /** Descargables: ni están en local ni se están descargando ya. */
    fun downloadable(tracks: List<RemoteTrack>): List<RemoteTrack> {
        val current = statuses.value
        return tracks.filter { t ->
            !t.isOwned && current[t.key()].let { it == null || it == DownloadStatus.FAILED || it == DownloadStatus.CANCELLED }
        }
    }

    fun download(tracks: List<RemoteTrack>, originUrl: String? = null) {
        val todo = downloadable(tracks)
        if (todo.isEmpty()) return
        viewModelScope.launch {
            if (dl.noticeAccepted()) dl.enqueue(todo, originUrl) else _pendingNotice.value = PendingDownload(todo, originUrl)
        }
    }

    fun confirmNotice() {
        val pending = _pendingNotice.value ?: return
        _pendingNotice.value = null
        viewModelScope.launch {
            dl.acceptNotice()
            dl.enqueue(pending.tracks, pending.originUrl)
        }
    }

    fun dismissNotice() {
        _pendingNotice.value = null
    }

    fun playLocal(trackId: Long) = dl.playLocal(trackId)

    /** Escucha previa (sin descargar) de las canciones de YouTube Music. */
    val preview: StateFlow<com.ferlagod.musika.data.discover.PreviewState> get() = dl.preview.state
    fun togglePreview(track: RemoteTrack) {
        dl.feedback.engaged(track)
        dl.preview.toggle(track)
    }
    fun stopPreview() = dl.preview.stop(resume = false)
}

@StringRes
fun discoverErrorRes(e: Throwable?): Int = when {
    e is LastFmException && e.isInvalidKey -> R.string.discover_error_lastfm_key
    e is IOException -> R.string.discover_error_network
    else -> R.string.discover_error_generic
}

/** Artistas con el mismo motivo: parecidos a [seed] o, si [byGenre], destacados del género [seed]. */
data class RecommendationGroup(val seed: String, val artists: List<DiscoveredItem.Artist>, val fromLikes: Boolean, val byGenre: Boolean = false)

data class GenrePlaylistGroup(val genre: String, val playlists: List<DiscoveredItem.Playlist>)

sealed interface GenreExploreState {
    data object Idle : GenreExploreState
    data object Loading : GenreExploreState
    data class Loaded(val discovery: GenreDiscovery) : GenreExploreState
    data class Error(@StringRes val message: Int) : GenreExploreState
}

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Results(val results: RemoteResults) : SearchState
    data class Error(@StringRes val message: Int) : SearchState
}

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val discover: DiscoverRepository,
    settings: SettingsRepository,
    library: LibraryRepository,
    private val dl: DiscoverDownloads,
) : DownloadingViewModel(dl) {

    private val feedback get() = dl.feedback

    /** Lo marcado como «No me interesa», para poder recuperarlo. */
    val hidden: StateFlow<List<HiddenRecommendation>> = feedback.hidden
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Canciones recomendadas tal y como se guardan, para ocultarlas por su clave. */
    private val trackItems: StateFlow<Map<String, DiscoveredItem.Track>> = discover.observeRecommendations()
        .map { items -> items.filterIsInstance<DiscoveredItem.Track>().associateBy { it.key } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun hideArtist(name: String) = feedback.hideArtist(name)
    fun hideItem(item: DiscoveredItem) = feedback.hideItem(item)
    fun hideTrack(track: RemoteTrack) {
        trackItems.value[discover.trackKey(track)]?.let(feedback::hideItem)
    }
    fun unhide(hidden: HiddenRecommendation) = feedback.unhide(hidden)
    fun clearHidden() = feedback.clearHidden()
    /** Abrir un artista o un mix es señal de interés: no se retira aunque salga muchos días. */
    fun opened(item: DiscoveredItem) = feedback.engaged(item.key)

    /** «Novedades de tus artistas»: discos recientes, del más destacado al menos. */
    val newReleases: StateFlow<List<DiscoveredItem.Album>> = discover.observeRecommendations()
        .map { items -> items.filterIsInstance<DiscoveredItem.Album>() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var releaseJob: Job? = null

    /**
     * Abre el álbum en YouTube Music para escucharlo o descargarlo. Si no aparece como álbum, busca
     * sus canciones con el buscador de Descubrir.
     */
    fun openRelease(release: DiscoveredItem.Album, open: (DiscoveredItem.Playlist) -> Unit) {
        releaseJob?.cancel()
        releaseJob = viewModelScope.launch {
            val album = discover.findAlbum(release.artist, release.title).getOrNull()
            if (album != null) {
                open(album)
            } else {
                _query.value = "${release.artist} ${release.title}"
                search()
            }
        }
    }

    /** Artistas agrupados por la semilla que los motivó; los grupos, por su mejor recomendación. */
    val groups: StateFlow<List<RecommendationGroup>> = discover.observeRecommendations()
        .map { items ->
            items.filterIsInstance<DiscoveredItem.Artist>()
                .groupBy { (it.reason is RecommendationReason.PopularInGenre) to it.reason.seed }
                .map { (group, artists) ->
                    RecommendationGroup(
                        seed = group.second,
                        artists = artists.take(MAX_PER_GROUP),
                        fromLikes = artists.first().reason is RecommendationReason.SimilarToLiked,
                        byGenre = group.first,
                    )
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** «Canciones nuevas para ti»: de las radios de tus Favoritas, sin nada que ya tengas. */
    val newTracks: StateFlow<List<RemoteTrack>> = discover.observeRecommendations()
        .map { items ->
            items.filterIsInstance<DiscoveredItem.Track>().map {
                RemoteTrack(it.title, it.artist, it.album, it.durationMs, sourceUrl = it.url, artworkUrl = it.artworkUrl)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Si las recomendaciones salen de Favoritas (o, si aún no hay, de lo que más escuchas). */
    val fromLikes: StateFlow<Boolean> = discover.observeRecommendations()
        .map { items -> items.any { it.reason is RecommendationReason.SimilarToLiked } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** «Mixes para ti», a partir de canciones de Favoritas (o de los artistas que más escuchas). */
    val mixes: StateFlow<List<DiscoveredItem.Playlist>> = discover.observeRecommendations()
        .map { items ->
            items.filterIsInstance<DiscoveredItem.Playlist>()
                .filterNot { it.reason is RecommendationReason.PopularInGenre }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Playlists recomendadas automáticamente para tus géneros más escuchados. */
    val genrePlaylists: StateFlow<List<GenrePlaylistGroup>> = discover.observeRecommendations()
        .map { items ->
            items.filterIsInstance<DiscoveredItem.Playlist>()
                .filter { it.reason is RecommendationReason.PopularInGenre }
                .groupBy { it.reason.seed }
                .map { (genre, list) -> GenrePlaylistGroup(genre, list) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Géneros más escuchados del usuario para la barra de exploración rápida. */
    val topGenres: StateFlow<List<String>> = discover.observeTopGenres(TOP_GENRES_LIMIT)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedGenre = MutableStateFlow<String?>(null)
    val selectedGenre: StateFlow<String?> = _selectedGenre.asStateFlow()

    private val _genreState = MutableStateFlow<GenreExploreState>(GenreExploreState.Idle)
    val genreState: StateFlow<GenreExploreState> = _genreState.asStateFlow()
    private var genreJob: Job? = null

    val usingLastFm: StateFlow<Boolean> = settings.settings.map { it.lastFmApiKey != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val activeDownloads: StateFlow<Int> = dl.activeCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val hasLibrary: StateFlow<Boolean> = library.observeTracks().map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _error = MutableStateFlow<Int?>(null)
    val error: StateFlow<Int?> = _error.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _search = MutableStateFlow<SearchState>(SearchState.Idle)
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var searchJob: Job? = null

    init {
        // La primera carga la lanza la pantalla al entrar (y cada vez que se vuelve a ella).
        // Al poner o quitar la clave de Last.fm cambian las recomendaciones.
        viewModelScope.launch {
            settings.settings.map { it.lastFmApiKey }.distinctUntilChanged().drop(1).collect { refresh(force = true) }
        }
    }

    fun refresh(force: Boolean = true) {
        if (_refreshing.value) return
        viewModelScope.launch {
            _refreshing.value = true
            val result = discover.refreshRecommendations(force)
            _error.value = result.exceptionOrNull()?.let(::discoverErrorRes)
            _refreshing.value = false
        }
    }

    fun onQueryChange(text: String) {
        _query.value = text
        if (text.isBlank()) clearSearch()
    }

    fun search() {
        val q = _query.value.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _search.value = SearchState.Loading
            _search.value = discover.search(q).fold(
                onSuccess = { SearchState.Results(it) },
                onFailure = { SearchState.Error(discoverErrorRes(it)) },
            )
        }
    }

    fun selectGenre(genre: String?) {
        val next = if (genre == null || genre == _selectedGenre.value) null else genre
        _selectedGenre.value = next
        genreJob?.cancel()
        if (next == null) {
            _genreState.value = GenreExploreState.Idle
            return
        }
        loadGenre(next)
    }

    fun retryGenre() {
        _selectedGenre.value?.let(::loadGenre)
    }

    private fun loadGenre(genre: String) {
        genreJob?.cancel()
        genreJob = viewModelScope.launch {
            _genreState.value = GenreExploreState.Loading
            _genreState.value = discover.exploreGenre(genre).fold(
                onSuccess = { GenreExploreState.Loaded(it) },
                onFailure = { GenreExploreState.Error(discoverErrorRes(it)) },
            )
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _query.value = ""
        _search.value = SearchState.Idle
    }

    private companion object {
        const val MAX_PER_GROUP = 12
        const val TOP_GENRES_LIMIT = 8
    }
}

sealed interface ArtistTracksState {
    data object Loading : ArtistTracksState
    data class Loaded(val tracks: List<RemoteTrack>) : ArtistTracksState
    data class Error(@StringRes val message: Int) : ArtistTracksState
}

@HiltViewModel
class DiscoverArtistViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val discover: DiscoverRepository,
    dl: DiscoverDownloads,
) : DownloadingViewModel(dl) {
    val route = savedState.toRoute<DiscoverArtistRoute>()

    private val _state = MutableStateFlow<ArtistTracksState>(ArtistTracksState.Loading)
    val state: StateFlow<ArtistTracksState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = ArtistTracksState.Loading
            _state.value = discover.topTracks(route.name).fold(
                onSuccess = { ArtistTracksState.Loaded(it) },
                onFailure = { ArtistTracksState.Error(discoverErrorRes(it)) },
            )
        }
    }
}

@HiltViewModel
class DiscoverPlaylistViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val discover: DiscoverRepository,
    dl: DiscoverDownloads,
) : DownloadingViewModel(dl) {
    val route = savedState.toRoute<DiscoverPlaylistRoute>()

    private val _state = MutableStateFlow<ArtistTracksState>(ArtistTracksState.Loading)
    val state: StateFlow<ArtistTracksState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = ArtistTracksState.Loading
            _state.value = discover.playlist(route.url).fold(
                onSuccess = { ArtistTracksState.Loaded(it.tracks) },
                onFailure = { ArtistTracksState.Error(discoverErrorRes(it)) },
            )
        }
    }
}
