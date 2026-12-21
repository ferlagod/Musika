package com.ferlagod.musika.ui.home

import androidx.lifecycle.viewModelScope
import com.ferlagod.musika.domain.model.Album
import com.ferlagod.musika.domain.model.LocalTrack
import com.ferlagod.musika.domain.playback.PlaybackController
import com.ferlagod.musika.domain.repository.LibraryRepository
import com.ferlagod.musika.domain.repository.PlayHistoryRepository
import com.ferlagod.musika.domain.repository.QueueRepository
import com.ferlagod.musika.domain.usecase.ObserveResolvedQueuesUseCase
import com.ferlagod.musika.ui.common.TrackActions
import com.ferlagod.musika.ui.common.TrackListViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import com.ferlagod.musika.domain.repository.FavoritesRepository
import com.ferlagod.musika.domain.repository.PlaylistRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private val sharing = SharingStarted.WhileSubscribed(5_000)
private const val RECENT_LIMIT = 30
private const val RECENT_ALBUMS = 12
private const val RECENTLY_ADDED = 20
private const val MOST_PLAYED = 20
private const val REDISCOVER = 16
private const val FAVORITE_ARTISTS = 12
/** Mínimo de escuchas para entrar en «Más escuchadas» y «Tus artistas favoritos». */
private const val MIN_PLAYS = 2

/** Cola mostrada en Inicio para reanudarla con un toque. */
data class HomeQueue(
    val id: Long,
    val name: String,
    val currentTrack: LocalTrack,
    val trackCount: Int,
    val isActive: Boolean,
)

/** Artista con sus reproducciones, para «Tus artistas favoritos». */
data class HomeArtist(val name: String, val plays: Int)

/** Cifras de los accesos directos de Inicio. */
data class HomeCounts(
    val favorites: Int = 0,
    val folders: Int = 0,
    val albums: Int = 0,
    val artists: Int = 0,
    val playlists: Int = 0,
)

data class HomeState(
    val recentTracks: List<LocalTrack> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    val queues: List<HomeQueue> = emptyList(),
    val libraryTrackCount: Int = 0,
    val recentlyAdded: List<LocalTrack> = emptyList(),
    val mostPlayed: List<LocalTrack> = emptyList(),
    val rediscover: List<LocalTrack> = emptyList(),
    val favoriteArtists: List<HomeArtist> = emptyList(),
    val counts: HomeCounts = HomeCounts(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    library: LibraryRepository,
    history: PlayHistoryRepository,
    observeResolvedQueues: ObserveResolvedQueuesUseCase,
    queues: QueueRepository,
    favorites: FavoritesRepository,
    playlists: PlaylistRepository,
    private val playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {

    private val allTracks: StateFlow<List<LocalTrack>> =
        library.observeTracks().stateIn(viewModelScope, sharing, emptyList())

    /**
     * Reproducciones por pista (de siempre). Se vuelve a leer cada vez que cambia el historial
     * reciente, es decir, al escuchar algo nuevo.
     */
    private val playStats: Flow<Map<Long, com.ferlagod.musika.domain.stats.TrackPlayStats>> = history.observeRecentTrackIds(1)
        .mapLatest { history.trackStats() }

    private val counts: Flow<HomeCounts> = combine(
        favorites.observeLikedIds(),
        library.observeAlbums(),
        library.observeArtists(),
        playlists.observePlaylists(),
        allTracks,
    ) { liked, albums, artists, lists, tracks ->
        HomeCounts(
            favorites = liked.size,
            folders = tracks.mapTo(HashSet()) { it.volumeName + ":" + it.folderPath }.size,
            albums = albums.size,
            artists = artists.size,
            playlists = lists.size,
        )
    }.flowOn(Dispatchers.Default)

    private val base: Flow<HomeState> = combine(
        history.observeRecentTrackIds(RECENT_LIMIT),
        allTracks,
        library.observeAlbums(),
        observeResolvedQueues(),
        queues.observeActiveQueueId(),
    ) { recentIds, tracks, albums, resolved, activeId ->
        val byId = tracks.associateBy { it.id }
        val recent = recentIds.mapNotNull { byId[it] }
        val albumsByKey = albums.associateBy { it.id }
        HomeState(
            recentTracks = recent,
            recentAlbums = recent.map { it.albumKey }.distinct().mapNotNull { albumsByKey[it] }.take(RECENT_ALBUMS),
            queues = resolved.filter { it.tracks.isNotEmpty() }.map { rq ->
                HomeQueue(
                    id = rq.queue.id,
                    name = rq.queue.name,
                    currentTrack = rq.queue.currentTrackId?.let { byId[it] } ?: rq.tracks.first(),
                    trackCount = rq.tracks.size,
                    isActive = rq.queue.id == activeId,
                )
            }.sortedByDescending { it.isActive },
            libraryTrackCount = tracks.size,
            recentlyAdded = tracks.sortedByDescending { it.dateAddedEpochSec }.take(RECENTLY_ADDED),
        )
    }.flowOn(Dispatchers.Default)

    /** `null` mientras carga. */
    val state: StateFlow<HomeState?> = combine(base, playStats, counts, allTracks, likedIds) { s, stats, c, tracks, liked ->
        val plays = stats.mapValues { it.value.plays }
        val byId = tracks.associateBy { it.id }
        val top = plays.entries.filter { it.value >= MIN_PLAYS }.sortedByDescending { it.value }
        // Por artista principal: así las colaboraciones suman al artista, no a «A feat. B»
        val artistPlays = HashMap<String, Int>()
        for ((id, n) in plays) {
            val name = byId[id]?.artistNames?.firstOrNull() ?: continue
            artistPlays[name] = (artistPlays[name] ?: 0) + n
        }
        // Redescubre: lo que escuchabas mucho y lleva meses sin sonar, más alguna sorpresa poco escuchada
        // (cambia una vez al día, no en cada escucha)
        val daySeed = java.time.LocalDate.now().toEpochDay()
        val rediscover = com.ferlagod.musika.data.discover.Rediscover.pick(
            tracks = tracks,
            stats = stats,
            likedIds = liked,
            recentIds = s.recentTracks.mapTo(HashSet()) { it.id },
            now = System.currentTimeMillis(),
            random = kotlin.random.Random(daySeed),
            n = REDISCOVER,
        )

        s.copy(
            mostPlayed = top.mapNotNull { byId[it.key] }.take(MOST_PLAYED),
            rediscover = rediscover,
            favoriteArtists = artistPlays.entries.filter { it.value >= MIN_PLAYS }
                .sortedByDescending { it.value }.take(FAVORITE_ARTISTS).map { HomeArtist(it.key, it.value) },
            counts = c,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, sharing, null)

    fun resumeQueue(queueId: Long) = viewModelScope.launch { playback.activateQueue(queueId, play = true) }

    fun shuffleAll() {
        allTracks.value.takeIf { it.isNotEmpty() }?.let { shuffle(it) }
    }
}
