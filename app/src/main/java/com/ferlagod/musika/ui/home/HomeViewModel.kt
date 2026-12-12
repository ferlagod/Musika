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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private val sharing = SharingStarted.WhileSubscribed(5_000)
private const val RECENT_LIMIT = 30
private const val RECENT_ALBUMS = 12

/** Cola mostrada en Inicio para reanudarla con un toque. */
data class HomeQueue(
    val id: Long,
    val name: String,
    val currentTrack: LocalTrack,
    val trackCount: Int,
    val isActive: Boolean,
)

data class HomeState(
    val recentTracks: List<LocalTrack> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    val queues: List<HomeQueue> = emptyList(),
    val libraryTrackCount: Int = 0,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    library: LibraryRepository,
    history: PlayHistoryRepository,
    observeResolvedQueues: ObserveResolvedQueuesUseCase,
    queues: QueueRepository,
    private val playback: PlaybackController,
    actions: TrackActions,
) : TrackListViewModel(actions) {

    private val allTracks: StateFlow<List<LocalTrack>> =
        library.observeTracks().stateIn(viewModelScope, sharing, emptyList())

    /** `null` mientras carga. */
    val state: StateFlow<HomeState?> = combine(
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
        )
    }.stateIn(viewModelScope, sharing, null)

    fun resumeQueue(queueId: Long) = viewModelScope.launch { playback.activateQueue(queueId, play = true) }

    fun shuffleAll() {
        allTracks.value.takeIf { it.isNotEmpty() }?.let { shuffle(it) }
    }
}
